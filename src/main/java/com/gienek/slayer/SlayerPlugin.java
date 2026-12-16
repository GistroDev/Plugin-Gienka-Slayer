/*
 * Copyright (c) 2026, Gienek
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.gienek.slayer;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Provides;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import javax.inject.Inject;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Skill;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.DBTableID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ServerNpcLoot;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStack;
import net.runelite.client.game.WorldService;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.worldhopper.ping.Ping;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.ImageUtil;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Slf4j
@PluginDescriptor(
	name = "Gienek Slayer Helper",
	internalName = "gienek-slayer",
	description = "Tracks your slayer task, remaining kills, and shows monster info",
	tags = {"slayer", "task", "kills"}
)
public class SlayerPlugin extends Plugin
{
	private static final int BOSS_TASK_ID = 98; // slayer task subtype id used for boss tasks

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private SlayerConfig config;

	@Inject
	private SlayerOverlay overlay;

	@Inject
	private SlayerNpcOverlay npcOverlay;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private SlayerPanel panel;

	@Inject
	private MonsterDb monsterDb;

	@Inject
	private WorldService worldService;

	@Inject
	private Gson gson;

	@Inject
	private ItemManager itemManager;

	@Inject
	private HornSound hornSound;

	private NavigationButton navigationButton;
	private final ScheduledExecutorService pingExecutor =
		Executors.newSingleThreadScheduledExecutor(r ->
		{
			Thread t = new Thread(r, "gienek-slayer-ping");
			t.setDaemon(true);
			return t;
		});
	private volatile int ping = -1;
	private volatile int currentWorldId = -1;

	// Synced task state (from game varps). Volatile: written on the client
	// thread (updateTask) and on the EDT (panel buttons), read on both.
	@Getter
	private volatile String taskName = "";
	@Getter
	private volatile int taskRemaining = -1;
	@Getter
	private volatile int taskInitial = -1;
	@Getter
	private volatile String taskLocation = "";
	@Getter
	private volatile String taskMaster = "";
	private volatile boolean taskSynced;

	// Manual task state (used only when there is no in-game task)
	private volatile int manualTotal = -1;
	private volatile int manualDone = 0;
	// When a manual task is set, the real task only takes over again
	// once its kill counter actually changes (i.e. you kill a task mob)
	private volatile boolean manualOverride;
	private volatile int realTaskRemainingAtOverride = -1;
	private volatile boolean taskCompleteAnnounced;

	@Getter
	private volatile MonsterDb.TaskMatch taskMatch;

	private static final int MAX_LOOT_ENTRIES = 500;
	private static final String LOOT_CONFIG_KEY = "taskLoot";
	private final List<LootEntry> lootEntries = new ArrayList<>();
	private volatile String lootTaskName = "";
	private volatile boolean lootDirty;

	// Slayer XP tracking (session totals + rolling 1h window for XP/hr)
	private static final long XP_WINDOW_MS = 60 * 60 * 1000L;
	private int lastSlayerXp = -1;
	private volatile long slayerXpGained;
	private final ConcurrentLinkedDeque<long[]> slayerXpEvents = new ConcurrentLinkedDeque<>();
	private volatile long xpRateCache;
	private volatile long xpRateCacheAt;

	public static class LootItem
	{
		public int id;
		public int qty;
		public String name = "";
		public long price;
	}

	public static class LootEntry
	{
		public String npc = "";
		public String task = "";
		public final List<LootItem> items = new ArrayList<>();
	}

	public int getTaskTotal()
	{
		return taskSynced ? taskInitial : manualTotal;
	}

	public int getTaskDone()
	{
		if (taskSynced)
		{
			return taskInitial > 0 ? Math.max(0, taskInitial - taskRemaining) : 0;
		}
		return manualDone;
	}

	public int getRemaining()
	{
		return taskSynced ? taskRemaining : (manualTotal < 0 ? -1 : Math.max(0, manualTotal - manualDone));
	}

	public boolean hasTask()
	{
		return !taskName.isEmpty();
	}

	public boolean isTaskComplete()
	{
		return taskSynced ? taskRemaining == 0 : (manualTotal >= 0 && manualDone >= manualTotal);
	}

	@Override
	protected void startUp() throws Exception
	{
		monsterDb.load();
		loadLoot();
		overlayManager.add(overlay);
		overlayManager.add(npcOverlay);
		clientThread.invoke(this::updateTask);
		pingExecutor.scheduleAtFixedRate(this::updatePing, 0, 5, TimeUnit.SECONDS);
		pingExecutor.scheduleAtFixedRate(this::flushLootIfDirty, 10, 10, TimeUnit.SECONDS);
		navigationButton = NavigationButton.builder()
			.tooltip("Gienek Slayer Helper")
			.icon(createIcon())
			.priority(5)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navigationButton);
		log.debug("Gienek Slayer Helper started!");
	}

	@Override
	protected void shutDown() throws Exception
	{
		if (lootDirty)
		{
			saveLoot();
		}
		pingExecutor.shutdownNow();
		panel.shutdown();
		clientToolbar.removeNavigation(navigationButton);
		overlayManager.remove(overlay);
		overlayManager.remove(npcOverlay);
		log.debug("Gienek Slayer Helper stopped!");
	}

	private static BufferedImage createIcon()
	{
		try
		{
			BufferedImage icon = javax.imageio.ImageIO.read(
				SlayerPlugin.class.getResourceAsStream("/slayer-icon.png"));
			if (icon != null)
			{
				return ImageUtil.resizeImage(icon, 16, 16);
			}
		}
		catch (java.io.IOException ignored)
		{
		}
		BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D graphics = image.createGraphics();
		graphics.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
			java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setColor(new java.awt.Color(220, 40, 40));
		graphics.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 14));
		graphics.drawString("S", 1, 13);
		graphics.dispose();
		return image;
	}

	/** Shared amount formatting ("12.3K", "1.2M") used by overlay and panel. */
	public static String formatAmount(long value)
	{
		if (value >= 1_000_000)
		{
			return String.format("%.1fM", value / 1_000_000.0);
		}
		if (value >= 10_000)
		{
			return String.format("%.1fK", value / 1_000.0);
		}
		return Long.toString(value);
	}

	public void setTask(String name, int total)
	{
		manualOverride = true;
		realTaskRemainingAtOverride = taskSynced ? taskRemaining : -1;
		taskSynced = false;
		taskName = name == null ? "" : name.trim();
		taskRemaining = -1;
		taskInitial = -1;
		taskLocation = "";
		taskMaster = "";
		manualTotal = total;
		manualDone = 0;
		taskMatch = taskName.isEmpty() ? null : monsterDb.resolveTask(taskName);
		syncLootTask(taskName);
	}

	public void clearTask()
	{
		if (taskSynced)
		{
			return;
		}
		manualOverride = false;
		realTaskRemainingAtOverride = -1;
		taskName = "";
		taskRemaining = -1;
		taskInitial = -1;
		taskLocation = "";
		taskMaster = "";
		manualTotal = -1;
		manualDone = 0;
		taskMatch = null;
	}

	public void adjustDone(int delta)
	{
		if (taskSynced)
		{
			return;
		}
		manualDone = Math.max(0, manualDone + delta);
	}

	public void restoreGameTask()
	{
		manualOverride = false;
		realTaskRemainingAtOverride = -1;
		if (taskSynced)
		{
			return;
		}
		taskName = "";
		taskRemaining = -1;
		taskInitial = -1;
		taskLocation = "";
		taskMaster = "";
		manualTotal = -1;
		manualDone = 0;
		taskMatch = null;
		clientThread.invokeLater(this::updateTask);
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		if (!config.npcSetTaskMenu())
		{
			return;
		}
		int type = event.getType();
		if (type < MenuAction.NPC_FIRST_OPTION.getId() || type > MenuAction.NPC_FIFTH_OPTION.getId())
		{
			return;
		}
		if (!"Attack".equalsIgnoreCase(event.getOption()))
		{
			return;
		}
		int npcIndex = event.getIdentifier();
		client.getMenu().createMenuEntry(-1)
			.setOption("Set as current task")
			.setTarget(event.getTarget())
			.setIdentifier(npcIndex)
			.setType(MenuAction.RUNELITE)
			.onClick(e -> setTaskFromNpc(e.getIdentifier()));
	}

	private void setTaskFromNpc(int npcIndex)
	{
		// getNpcs() covers all world views, including instanced areas
		NPC npc = null;
		for (NPC candidate : client.getNpcs())
		{
			if (candidate.getIndex() == npcIndex)
			{
				npc = candidate;
				break;
			}
		}
		if (npc == null)
		{
			return;
		}
		String name = npc.getName();
		if (name == null || name.isEmpty())
		{
			NPCComposition composition = npc.getTransformedComposition();
			name = composition != null ? composition.getName() : null;
		}
		if (name == null || name.isEmpty())
		{
			return;
		}
		setTask(name.replace('\u00A0', ' ').trim(), -1);
	}

	public JsonObject getMonsterOverride()
	{
		return monsterDb.getOverride(taskMatch);
	}

	public java.util.List<SlayerMonster> getTaskMonsters()
	{
		return taskMatch == null ? java.util.Collections.emptyList() : taskMatch.monsters;
	}

	public boolean isTaskNpc(NPC npc)
	{
		if (npc == null)
		{
			return false;
		}
		if (matchesTaskNpc(npc.getId(), npc.getTransformedComposition()))
		{
			return true;
		}
		// Some NPCs transform into a different composition - fall back to the base one
		return matchesTaskNpc(npc.getId(), npc.getComposition());
	}

	private boolean matchesTaskNpc(int npcId, NPCComposition composition)
	{
		if (taskMatch == null || composition == null)
		{
			return false;
		}
		if (taskMatch.npcIds.contains(npcId))
		{
			return true;
		}
		if (!hasAttackAction(composition.getActions()))
		{
			return false;
		}
		String name = composition.getName();
		return name != null && taskMatch.keys.contains(normalizeNpcName(name));
	}

	private static boolean hasAttackAction(String[] actions)
	{
		if (actions == null)
		{
			return false;
		}
		for (String action : actions)
		{
			if ("Attack".equals(action) || "Pick".equals(action))
			{
				return true;
			}
		}
		return false;
	}

	// Client thread only - normalizeKey is regex-heavy and this runs per NPC per frame
	private final Map<String, String> npcNameKeyCache = new HashMap<>();

	private String normalizeNpcName(String name)
	{
		String clean = name.replace('\u00A0', ' ');
		return npcNameKeyCache.computeIfAbsent(clean, MonsterDb::normalizeKey);
	}

	public List<LootEntry> getLootEntries()
	{
		synchronized (lootEntries)
		{
			return new ArrayList<>(lootEntries);
		}
	}

	public int getLootEntryCount()
	{
		synchronized (lootEntries)
		{
			return lootEntries.size();
		}
	}

	public void clearLoot()
	{
		synchronized (lootEntries)
		{
			lootEntries.clear();
		}
		saveLoot();
	}

	public String getLootTaskName()
	{
		return lootTaskName;
	}

	private void syncLootTask(String name)
	{
		// Loot is kept as history across tasks - entries are tagged with the
		// task they dropped on, so nothing is cleared when the task changes.
		if (!name.equals(lootTaskName))
		{
			lootTaskName = name;
			markLootDirty();
		}
	}

	private void markLootDirty()
	{
		lootDirty = true;
	}

	private void flushLootIfDirty()
	{
		if (lootDirty)
		{
			lootDirty = false;
			saveLoot();
		}
	}

	@Subscribe
	public void onServerNpcLoot(ServerNpcLoot event)
	{
		NPCComposition composition = event.getComposition();
		if (taskMatch == null)
		{
			log.debug("Loot skipped, no task: {}", composition == null ? "?" : composition.getName());
			return;
		}
		if (composition == null || !matchesTaskNpc(composition.getId(), composition))
		{
			log.debug("Loot skipped, not task npc: {}", composition == null ? "?" : composition.getName());
			return;
		}
		LootEntry entry = new LootEntry();
		String npcName = composition.getName();
		entry.npc = npcName == null ? "Unknown" : npcName;
		entry.task = lootTaskName.isEmpty() ? taskName : lootTaskName;
		for (ItemStack stack : event.getItems())
		{
			LootItem item = new LootItem();
			item.id = stack.getId();
			item.qty = stack.getQuantity();
			try
			{
				var comp = itemManager.getItemComposition(item.id);
				item.name = comp != null ? comp.getMembersName() : "";
				item.price = itemManager.getItemPrice(item.id);
			}
			catch (Exception ignored)
			{
			}
			entry.items.add(item);
		}
		if (entry.items.isEmpty())
		{
			return;
		}
		log.debug("Loot recorded: {} with {} items", entry.npc, entry.items.size());
		synchronized (lootEntries)
		{
			lootEntries.add(0, entry);
			while (lootEntries.size() > MAX_LOOT_ENTRIES)
			{
				lootEntries.remove(lootEntries.size() - 1);
			}
		}
		markLootDirty();
	}

	private void loadLoot()
	{
		lootEntries.clear();
		lootTaskName = "";
		String json = configManager.getConfiguration("gienek-slayer", LOOT_CONFIG_KEY);
		if (json == null || json.isEmpty())
		{
			return;
		}
		try
		{
			JsonObject obj = gson.fromJson(json, JsonObject.class);
			lootTaskName = obj.has("task") ? obj.get("task").getAsString() : "";
			JsonArray entries = obj.getAsJsonArray("entries");
			if (entries == null)
			{
				return;
			}
			for (JsonElement el : entries)
			{
				JsonObject e = el.getAsJsonObject();
				LootEntry entry = new LootEntry();
				entry.npc = e.has("npc") ? e.get("npc").getAsString() : "";
				entry.task = e.has("task") ? e.get("task").getAsString() : "";
				JsonArray items = e.getAsJsonArray("items");
				if (items != null)
				{
					for (JsonElement ie : items)
					{
						JsonObject io = ie.getAsJsonObject();
						if (!io.has("id") || io.get("id").isJsonNull())
						{
							continue;
						}
						LootItem item = new LootItem();
						item.id = io.get("id").getAsInt();
						item.qty = io.has("qty") ? io.get("qty").getAsInt() : 1;
						item.name = io.has("name") ? io.get("name").getAsString() : "";
						item.price = io.has("price") ? io.get("price").getAsLong() : 0;
						entry.items.add(item);
					}
				}
				if (!entry.items.isEmpty())
				{
					lootEntries.add(entry);
				}
				if (lootEntries.size() >= MAX_LOOT_ENTRIES)
				{
					break;
				}
			}
		}
		catch (Exception e)
		{
			log.warn("Failed to load slayer loot", e);
		}
	}

	private void saveLoot()
	{
		JsonObject obj = new JsonObject();
		obj.addProperty("task", lootTaskName);
		JsonArray entries = new JsonArray();
		synchronized (lootEntries)
		{
			for (LootEntry entry : lootEntries)
			{
				JsonObject e = new JsonObject();
				e.addProperty("npc", entry.npc);
				e.addProperty("task", entry.task);
				JsonArray items = new JsonArray();
				for (LootItem item : entry.items)
				{
					JsonObject io = new JsonObject();
					io.addProperty("id", item.id);
					io.addProperty("qty", item.qty);
					io.addProperty("name", item.name);
					io.addProperty("price", item.price);
					items.add(io);
				}
				e.add("items", items);
				entries.add(e);
			}
		}
		obj.add("entries", entries);
		configManager.setConfiguration("gienek-slayer", LOOT_CONFIG_KEY, gson.toJson(obj));
	}

	public int getPing()
	{
		return ping;
	}

	private void updatePing()
	{
		// Client API must only be touched on the client thread - the world id is
		// mirrored to a volatile field there. worldService.getWorlds() reads a
		// cache maintained by WorldService and is safe off the client thread.
		clientThread.invokeLater(() -> currentWorldId = client.getWorld());
		try
		{
			int worldId = currentWorldId;
			if (worldId < 0)
			{
				ping = -1;
				return;
			}
			net.runelite.http.api.worlds.World world = null;
			for (net.runelite.http.api.worlds.World w : worldService.getWorlds().getWorlds())
			{
				if (w.getId() == worldId)
				{
					world = w;
					break;
				}
			}
			ping = world == null ? -1 : Ping.ping(world, true);
		}
		catch (Exception e)
		{
			ping = -1;
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged event)
	{
		if (event.getSkill() != Skill.SLAYER)
		{
			return;
		}
		int xp = event.getXp();
		if (lastSlayerXp < 0)
		{
			lastSlayerXp = xp;
			return;
		}
		long gained = xp - lastSlayerXp;
		lastSlayerXp = xp;
		if (gained <= 0)
		{
			return;
		}
		slayerXpGained += gained;
		slayerXpEvents.add(new long[]{System.currentTimeMillis(), gained});
	}

	public long getSlayerXpGained()
	{
		return slayerXpGained;
	}

	public long getSlayerXpPerHour()
	{
		// Cached - called every frame from the overlay
		long now = System.currentTimeMillis();
		if (now - xpRateCacheAt < 1000)
		{
			return xpRateCache;
		}
		long cutoff = now - XP_WINDOW_MS;
		// Events are appended in time order, so expired entries sit at the head
		while (true)
		{
			long[] head = slayerXpEvents.peekFirst();
			if (head == null || head[0] >= cutoff)
			{
				break;
			}
			slayerXpEvents.pollFirst();
		}
		long total = 0;
		long oldest = now;
		for (long[] e : slayerXpEvents)
		{
			total += e[1];
			oldest = Math.min(oldest, e[0]);
		}
		// Extrapolate the observed window to a full hour
		long span = Math.max(1, now - oldest);
		xpRateCache = span < 60_000 ? 0 : total * XP_WINDOW_MS / span;
		xpRateCacheAt = now;
		return xpRateCache;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGGED_IN)
		{
			clientThread.invokeLater(this::updateTask);
		}
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		int varpId = event.getVarpId();
		int varbitId = event.getVarbitId();
		if (varpId == VarPlayerID.SLAYER_COUNT
			|| varpId == VarPlayerID.SLAYER_AREA
			|| varpId == VarPlayerID.SLAYER_TARGET
			|| varbitId == VarbitID.SLAYER_TARGET_BOSSID
			|| varpId == VarPlayerID.SLAYER_COUNT_ORIGINAL
			|| varbitId == VarbitID.SLAYER_MODIFIER_ID
			|| varbitId == VarbitID.SLAYER_MODIFIER_VALUE
			|| varbitId == VarbitID.SLAYER_MODIFIER_NEGATIVE)
		{
			clientThread.invokeLater(this::updateTask);
		}
	}

	private void updateTask()
	{
		try
		{
			updateTask0();
		}
		catch (Exception e)
		{
			log.warn("Slayer task sync failed", e);
		}
	}

	private void updateTask0()
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}

		int remaining = client.getVarpValue(VarPlayerID.SLAYER_COUNT);
		if (remaining > 0)
		{
			taskCompleteAnnounced = false;
			int taskId = client.getVarpValue(VarPlayerID.SLAYER_TARGET);
			String name = resolveTaskName(taskId);
			if (name == null)
			{
				return;
			}

			int initial = client.getVarpValue(VarPlayerID.SLAYER_COUNT_ORIGINAL);
			if (client.getVarbitValue(VarbitID.SLAYER_MODIFIER_ID) == 2)
			{
				boolean isNegative = client.getVarbitValue(VarbitID.SLAYER_MODIFIER_NEGATIVE) == 1;
				int modifierValue = client.getVarbitValue(VarbitID.SLAYER_MODIFIER_VALUE);
				initial += isNegative ? -modifierValue : modifierValue;
			}

			String location = resolveArea(client.getVarpValue(VarPlayerID.SLAYER_AREA));
			String master = resolveSlayerMaster();

			if (!taskSynced && manualOverride)
			{
				if (realTaskRemainingAtOverride < 0)
				{
					realTaskRemainingAtOverride = remaining;
					return;
				}
				if (remaining == realTaskRemainingAtOverride)
				{
					return;
				}
				// Kill counter changed (kill on the real task, or task changed) - let the real task take over
				manualOverride = false;
				realTaskRemainingAtOverride = -1;
			}

			if (!taskSynced || !taskName.equals(name) || taskRemaining != remaining
				|| taskInitial != initial || !taskLocation.equals(location == null ? "" : location)
				|| !taskMaster.equals(master))
			{
				log.debug("Slayer task sync: {} left of {} ({}) at {} from {}", remaining, initial, name, location, master);
			}
			taskSynced = true;
			taskName = name;
			taskRemaining = remaining;
			taskInitial = initial;
			taskLocation = location == null ? "" : location;
			taskMaster = master;
			taskMatch = monsterDb.resolveTask(name);
			syncLootTask(name);
		}
		else
		{
			// Play the completion sound once when a real task ends, even while a
			// manual/NPC task is overriding the display
			boolean realTaskEnded = taskSynced || realTaskRemainingAtOverride > 0;
			if (realTaskEnded && !taskCompleteAnnounced)
			{
				log.debug("Slayer task complete: {}", taskName.isEmpty() ? "(overridden)" : taskName);
				hornSound.playTaskComplete();
				taskCompleteAnnounced = true;
			}
			if (taskSynced)
			{
				taskSynced = false;
				taskName = "";
				taskRemaining = -1;
				taskInitial = -1;
				taskLocation = "";
				taskMaster = "";
				taskMatch = null;
			}
		}
	}

	private String resolveSlayerMaster()
	{
		switch (client.getVarbitValue(VarbitID.SLAYER_MASTER))
		{
			case 1: return "Turael / Aya";
			case 2: return "Mazchna";
			case 3: return "Vannaka";
			case 4: return "Chaeldar";
			case 5: return "Duradel / Kuradal";
			case 6: return "Nieve / Steve";
			case 7: return "Krystilia";
			case 8: return "Konar";
			case 9: return "Spria";
			case 10: return "Mortimer";
			default: return "";
		}
	}

	private String resolveTaskName(int taskId)
	{
		int taskDBRow;
		if (taskId == BOSS_TASK_ID)
		{
			var bossRows = client.getDBRowsByValue(
				DBTableID.SlayerTaskSublist.ID,
				DBTableID.SlayerTaskSublist.COL_TASK_SUBTABLE_ID,
				0,
				client.getVarbitValue(VarbitID.SLAYER_TARGET_BOSSID));
			if (bossRows.isEmpty())
			{
				return null;
			}
			taskDBRow = (Integer) client.getDBTableField(bossRows.get(0), DBTableID.SlayerTaskSublist.COL_TASK, 0)[0];
		}
		else
		{
			var taskRows = client.getDBRowsByValue(DBTableID.SlayerTask.ID, DBTableID.SlayerTask.COL_ID, 0, taskId);
			if (taskRows.isEmpty())
			{
				return null;
			}
			taskDBRow = taskRows.get(0);
		}

		Object name = client.getDBTableField(taskDBRow, DBTableID.SlayerTask.COL_NAME_UPPERCASE, 0)[0];
		if (name == null)
		{
			return null;
		}
		String str = name.toString().trim();
		if (str.isEmpty())
		{
			return null;
		}
		if (str.equals(str.toUpperCase(java.util.Locale.ROOT)))
		{
			return str.substring(0, 1).toUpperCase(java.util.Locale.ROOT)
				+ str.substring(1).toLowerCase(java.util.Locale.ROOT);
		}
		return str.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + str.substring(1);
	}

	private String resolveArea(int areaId)
	{
		if (areaId <= 0)
		{
			return null;
		}
		var areaRows = client.getDBRowsByValue(DBTableID.SlayerArea.ID, DBTableID.SlayerArea.COL_AREA_ID, 0, areaId);
		if (areaRows.isEmpty())
		{
			return null;
		}
		Object name = client.getDBTableField(areaRows.get(0), DBTableID.SlayerArea.COL_AREA_NAME_IN_HELPER, 0)[0];
		return name == null ? null : name.toString();
	}

	@Provides
	SlayerConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(SlayerConfig.class);
	}
}

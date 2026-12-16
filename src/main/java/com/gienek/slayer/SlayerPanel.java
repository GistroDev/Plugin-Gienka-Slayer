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
import com.google.gson.JsonParser;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.FlatTextField;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.LinkBrowser;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class SlayerPanel extends PluginPanel
{
	private static final String CONFIG_GROUP = "gienek-slayer";
	private static final Color ACCENT_YELLOW = new Color(255, 235, 80);
	private static final Color ACCENT_BLUE = new Color(90, 200, 255);
	private static final int LOOT_COLS = 5;
	private static final long RARE_DROP_GP = 50_000;

	private final SlayerPlugin plugin;
	private final SlayerConfig config;
	private final ConfigManager configManager;
	private final ItemManager itemManager;
	private final OkHttpClient httpClient;
	private final Gson gson;
	private final HornSound hornSound;

	private IconTextField itemSearchBar;
	private final JPanel itemResultsPanel = new JPanel();
	private volatile List<JsonObject> priceItems = new ArrayList<>();
	private volatile boolean priceItemsLoading;
	private volatile long priceItemsLoadedAt;
	private IconTextField wikiSearchBar;
	private final JPanel wikiResultsPanel = new JPanel();

	private final JLabel taskNameLabel = new JLabel("No task", SwingConstants.LEFT);
	private final JLabel killsLabel = new JLabel("-", SwingConstants.RIGHT);
	private final JLabel remainingLabel = new JLabel("-", SwingConstants.RIGHT);
	private final JLabel masterLabel = new JLabel("", SwingConstants.LEFT);
	private final JLabel taskImageLabel = new JLabel();
	private final Map<String, javax.swing.ImageIcon> monsterImageCache = new HashMap<>();
	// ConcurrentHashMap forbids null values - misses are tracked in a separate set
	private final Map<String, javax.swing.ImageIcon> wikiImageCache = new java.util.concurrent.ConcurrentHashMap<>();
	private final Set<String> wikiImageMisses = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private final Set<String> wikiImagePending = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private final Map<String, JsonObject> wikiInfoCache = new java.util.concurrent.ConcurrentHashMap<>();
	private final Set<String> wikiInfoPending = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private final JLabel xpGainedLabel = new JLabel("-", SwingConstants.LEFT);
	private final JLabel xpRateLabel = new JLabel("-", SwingConstants.LEFT);
	private final JLabel monsterNameLabel = new JLabel("-", SwingConstants.LEFT);
	private final JLabel statsLabel = new JLabel("-", SwingConstants.LEFT);
	private final JLabel attackLabel = new JLabel("-", SwingConstants.LEFT);
	private final JLabel slayerLabel = new JLabel("-", SwingConstants.LEFT);
	private final JLabel weaknessLabel = new JLabel("-", SwingConstants.LEFT);
	private final JLabel styleLabel = new JLabel("-", SwingConstants.LEFT);
	private final JLabel needsLabel = new JLabel("-", SwingConstants.LEFT);
	private final JLabel locationLabel = new JLabel("-", SwingConstants.LEFT);
	private String lastTaskKey = "";
	private JPanel lootListPanel;
	private int lastLootCount = -1;
	private final Set<String> expandedHistoryTasks = new HashSet<>();
	private final JLabel clockLabel = new JLabel("", SwingConstants.CENTER);
	private final JLabel pingLabel = new JLabel("", SwingConstants.CENTER);
	private Timer refreshTimer;
	private Timer priceItemsTimer;
	private Timer wikiDebounceTimer;
	private Timer itemDebounceTimer;
	private static final java.time.format.DateTimeFormatter CLOCK_FORMAT =
		java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");

	@Inject
	SlayerPanel(SlayerPlugin plugin, SlayerConfig config, ConfigManager configManager,
		ItemManager itemManager, OkHttpClient httpClient, Gson gson, HornSound hornSound)
	{
		this.plugin = plugin;
		this.config = config;
		this.configManager = configManager;
		this.itemManager = itemManager;
		this.httpClient = httpClient;
		this.gson = gson;
		this.hornSound = hornSound;

		setBorder(BorderFactory.createEmptyBorder(4, 10, 10, 10));
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setLayout(new GridBagLayout());

		GridBagConstraints c = new GridBagConstraints();
		c.fill = GridBagConstraints.HORIZONTAL;
		c.gridx = 0;
		c.gridy = 0;
		c.weightx = 1;
		c.weighty = 0;
		c.insets = new Insets(0, 0, 10, 0);

		// Logo
		try
		{
			java.awt.image.BufferedImage raw = javax.imageio.ImageIO.read(
				SlayerPanel.class.getResourceAsStream("/slayer-icon.png"));
			int logoW = PluginPanel.PANEL_WIDTH - 4;
			int logoH = (int) Math.round(logoW * (double) raw.getHeight() / raw.getWidth());
			java.awt.image.BufferedImage logo = ImageUtil.resizeImage(raw, logoW, logoH);
			JLabel logoLabel = new JLabel(new javax.swing.ImageIcon(logo));
			logoLabel.setAlignmentX(JPanel.CENTER_ALIGNMENT);
			logoLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			logoLabel.setToolTipText("Play horn");
			logoLabel.addMouseListener(new java.awt.event.MouseAdapter()
			{
				@Override
				public void mouseClicked(java.awt.event.MouseEvent e)
				{
					hornSound.playLogo();
				}
			});
			c.insets = new Insets(0, -10, 10, -10);
			add(logoLabel, c);
			c.insets = new Insets(0, 0, 10, 0);
		}
		catch (java.io.IOException e)
		{
			// no logo
		}
		c.gridy++;

		clockLabel.setFont(FontManager.getRunescapeSmallFont());
		clockLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		add(clockLabel, c);
		c.gridy++;

		pingLabel.setFont(FontManager.getRunescapeSmallFont());
		pingLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		add(pingLabel, c);
		c.gridy++;

		// Current Task card
		JPanel taskCard = cardPanel();
		taskCard.setLayout(new BorderLayout());
		taskCard.add(headerLabel("Current Task"), BorderLayout.NORTH);

		JPanel taskBody = new JPanel();
		taskBody.setLayout(new BoxLayout(taskBody, BoxLayout.Y_AXIS));
		taskBody.setOpaque(false);
		taskBody.setBorder(new EmptyBorder(4, 0, 0, 0));

		JPanel nameRow = new JPanel();
		nameRow.setLayout(new BoxLayout(nameRow, BoxLayout.X_AXIS));
		nameRow.setOpaque(false);
		nameRow.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		taskImageLabel.setPreferredSize(new Dimension(48, 48));
		taskImageLabel.setMinimumSize(new Dimension(48, 48));
		taskImageLabel.setMaximumSize(new Dimension(48, 48));
		taskImageLabel.setHorizontalAlignment(SwingConstants.CENTER);
		taskImageLabel.setVerticalAlignment(SwingConstants.CENTER);
		nameRow.add(taskImageLabel);
		nameRow.add(Box.createHorizontalStrut(8));

		JPanel nameCol = new JPanel();
		nameCol.setLayout(new BoxLayout(nameCol, BoxLayout.Y_AXIS));
		nameCol.setOpaque(false);

		taskNameLabel.setFont(FontManager.getRunescapeBoldFont());
		taskNameLabel.setForeground(ACCENT_YELLOW);
		taskNameLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		nameCol.add(taskNameLabel);

		killsLabel.setFont(FontManager.getRunescapeSmallFont());
		killsLabel.setForeground(Color.WHITE);
		killsLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		nameCol.add(killsLabel);

		remainingLabel.setFont(FontManager.getRunescapeSmallFont());
		remainingLabel.setForeground(ACCENT_BLUE);
		remainingLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		nameCol.add(remainingLabel);

		masterLabel.setFont(FontManager.getRunescapeSmallFont());
		masterLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		masterLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		masterLabel.setBorder(new EmptyBorder(2, 0, 0, 0));
		nameCol.add(masterLabel);

		nameRow.add(nameCol);
		taskBody.add(nameRow);

		JPanel taskButtons = new JPanel();
		taskButtons.setLayout(new javax.swing.BoxLayout(taskButtons, javax.swing.BoxLayout.X_AXIS));
		taskButtons.setOpaque(false);
		taskButtons.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		taskButtons.setBorder(new EmptyBorder(4, 0, 0, 0));

		JButton minus = smallButton("-1");
		minus.addActionListener(e -> plugin.adjustDone(-1));
		taskButtons.add(minus);
		taskButtons.add(javax.swing.Box.createHorizontalStrut(4));

		JButton plus = smallButton("+1");
		plus.addActionListener(e -> plugin.adjustDone(1));
		taskButtons.add(plus);
		taskButtons.add(javax.swing.Box.createHorizontalStrut(4));

		JButton reset = smallButton("Reset");
		reset.addActionListener(e -> plugin.restoreGameTask());
		taskButtons.add(reset);
		taskButtons.add(javax.swing.Box.createHorizontalStrut(4));

		JButton clear = smallButton("Clear");
		clear.addActionListener(e -> plugin.clearTask());
		taskButtons.add(clear);

		taskBody.add(taskButtons);
		taskCard.add(taskBody, BorderLayout.CENTER);
		add(taskCard, c);
		c.gridy++;

		// Slayer XP card
		JPanel xpCard = cardPanel();
		xpCard.setLayout(new BorderLayout());
		xpCard.add(headerLabel("Slayer XP"), BorderLayout.NORTH);

		JPanel xpBody = new JPanel();
		xpBody.setLayout(new BoxLayout(xpBody, BoxLayout.Y_AXIS));
		xpBody.setOpaque(false);
		xpBody.setBorder(new EmptyBorder(4, 0, 0, 0));

		xpGainedLabel.setFont(FontManager.getRunescapeSmallFont());
		xpGainedLabel.setForeground(Color.WHITE);
		xpGainedLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		xpBody.add(xpGainedLabel);

		xpRateLabel.setFont(FontManager.getRunescapeSmallFont());
		xpRateLabel.setForeground(ACCENT_BLUE);
		xpRateLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		xpRateLabel.setBorder(new EmptyBorder(2, 0, 0, 0));
		xpBody.add(xpRateLabel);

		xpCard.add(xpBody, BorderLayout.CENTER);
		add(xpCard, c);
		c.gridy++;

		// Task loot card (Loot Tracker style)
		JPanel lootCard = cardPanel();
		lootCard.setLayout(new BorderLayout());

		JPanel lootHeader = new JPanel(new BorderLayout());
		lootHeader.setOpaque(false);

		lootHeader.add(headerLabel("Task Loot"), BorderLayout.WEST);

		JButton lootReset = smallButton("Reset");
		lootReset.addActionListener(e -> plugin.clearLoot());
		lootHeader.add(lootReset, BorderLayout.EAST);
		lootCard.add(lootHeader, BorderLayout.NORTH);

		lootListPanel = new LootListPanel();
		lootListPanel.setBorder(new EmptyBorder(4, 0, 0, 0));
		lootCard.add(lootListPanel, BorderLayout.CENTER);
		add(lootCard, c);
		c.gridy++;

		// Monster info card
		JPanel infoCard = cardPanel();
		infoCard.setLayout(new BorderLayout());
		infoCard.add(headerLabel("Monster Info"), BorderLayout.NORTH);

		JPanel infoBody = new JPanel();
		infoBody.setLayout(new BoxLayout(infoBody, BoxLayout.Y_AXIS));
		infoBody.setOpaque(false);
		infoBody.setBorder(new EmptyBorder(4, 0, 0, 0));

		monsterNameLabel.setFont(FontManager.getRunescapeBoldFont());
		monsterNameLabel.setForeground(Color.WHITE);
		monsterNameLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		infoBody.add(monsterNameLabel);

		statsLabel.setFont(FontManager.getRunescapeSmallFont());
		statsLabel.setBorder(new EmptyBorder(3, 0, 1, 0));
		statsLabel.setForeground(Color.WHITE);
		statsLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		infoBody.add(statsLabel);

		attackLabel.setFont(FontManager.getRunescapeSmallFont());
		attackLabel.setBorder(new EmptyBorder(2, 0, 1, 0));
		attackLabel.setForeground(Color.WHITE);
		attackLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		infoBody.add(attackLabel);

		slayerLabel.setFont(FontManager.getRunescapeSmallFont());
		slayerLabel.setBorder(new EmptyBorder(2, 0, 1, 0));
		slayerLabel.setForeground(ACCENT_YELLOW);
		slayerLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		infoBody.add(slayerLabel);

		weaknessLabel.setFont(FontManager.getRunescapeSmallFont());
		weaknessLabel.setBorder(new EmptyBorder(2, 0, 1, 0));
		weaknessLabel.setForeground(Color.WHITE);
		weaknessLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		infoBody.add(weaknessLabel);

		styleLabel.setFont(FontManager.getRunescapeSmallFont());
		styleLabel.setBorder(new EmptyBorder(2, 0, 1, 0));
		styleLabel.setForeground(Color.WHITE);
		styleLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		infoBody.add(styleLabel);

		needsLabel.setFont(FontManager.getRunescapeSmallFont());
		needsLabel.setBorder(new EmptyBorder(2, 0, 1, 0));
		needsLabel.setForeground(Color.WHITE);
		needsLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		infoBody.add(needsLabel);

		locationLabel.setFont(FontManager.getRunescapeSmallFont());
		locationLabel.setForeground(Color.WHITE);
		locationLabel.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		locationLabel.setBorder(new EmptyBorder(4, 0, 0, 0));
		infoBody.add(locationLabel);

		JButton wikiButton = smallButton("Open Wiki");
		wikiButton.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		wikiButton.setBorder(new EmptyBorder(4, 0, 0, 0));
		wikiButton.addActionListener(e ->
		{
			List<SlayerMonster> monsters = plugin.getTaskMonsters();
			String url;
			if (!monsters.isEmpty() && monsters.get(0).wiki != null && !monsters.get(0).wiki.isEmpty())
			{
				url = monsters.get(0).wiki;
			}
			else
			{
				url = "https://oldschool.runescape.wiki/w/Special:Search?search="
					+ java.net.URLEncoder.encode(plugin.getTaskName(), java.nio.charset.StandardCharsets.UTF_8);
			}
			LinkBrowser.browse(url);
		});
		infoBody.add(wikiButton);

		infoCard.add(infoBody, BorderLayout.CENTER);
		add(infoCard, c);
		c.gridy++;

		// Manual task card
		JPanel manualCard = cardPanel();
		manualCard.setLayout(new BorderLayout());
		manualCard.add(headerLabel("Set Task Manually"), BorderLayout.NORTH);

		JPanel manualBody = new JPanel(new GridBagLayout());
		manualBody.setOpaque(false);
		manualBody.setBorder(new EmptyBorder(4, 0, 0, 0));

		GridBagConstraints m = new GridBagConstraints();
		m.fill = GridBagConstraints.HORIZONTAL;
		m.weightx = 1;
		m.insets = new Insets(0, 0, 4, 0);

		JTextField nameField = styledField("e.g. Aberrant spectres");
		m.gridy = 0;
		manualBody.add(fieldLabel("Monster / Task"), m);
		m.gridy = 1;
		manualBody.add(nameField, m);

		JTextField countField = styledField("e.g. 50");
		m.gridy = 2;
		m.insets = new Insets(6, 0, 0, 0);
		manualBody.add(fieldLabel("Total kills (optional)"), m);
		m.gridy = 3;
		m.insets = new Insets(2, 0, 0, 0);
		manualBody.add(countField, m);

		JButton setButton = smallButton("Set Task");
		setButton.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		m.gridy = 4;
		m.insets = new Insets(8, 0, 0, 0);
		manualBody.add(setButton, m);
		setButton.addActionListener(e ->
		{
			String name = nameField.getText().trim();
			if (name.isEmpty())
			{
				return;
			}
			int total = -1;
			String countText = countField.getText().trim();
			if (!countText.isEmpty())
			{
				try
				{
					total = Integer.parseInt(countText);
				}
				catch (NumberFormatException ignored)
				{
				}
			}
			plugin.setTask(name, total);
		});

		JLabel manualHint = new JLabel("<html>Only used when you have no in-game task.<br>Your real task always takes priority.</html>");
		manualHint.setFont(FontManager.getRunescapeSmallFont());
		manualHint.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		manualHint.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		manualHint.setBorder(new EmptyBorder(6, 0, 0, 0));
		m.gridy = 5;
		m.insets = new Insets(6, 0, 0, 0);
		manualBody.add(manualHint, m);

		manualCard.add(manualBody, BorderLayout.CENTER);
		add(manualCard, c);
		c.gridy++;

		// OSRS Wiki search card
		JPanel wikiCard = cardPanel();
		wikiCard.setLayout(new BorderLayout());

		JPanel wikiHeader = new JPanel(new BorderLayout());
		wikiHeader.setOpaque(false);
		wikiHeader.add(headerLabel("OSRS Wiki"), BorderLayout.WEST);
		wikiCard.add(wikiHeader, BorderLayout.NORTH);

		wikiSearchBar = new IconTextField();
		wikiSearchBar.setIcon(IconTextField.Icon.SEARCH);
		wikiSearchBar.setPreferredSize(new java.awt.Dimension(0, 26));
		wikiSearchBar.setMinimumSize(new java.awt.Dimension(0, 26));
		wikiSearchBar.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 26));
		wikiSearchBar.setBackground(ColorScheme.DARK_GRAY_COLOR);
		wikiSearchBar.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		JTextField wikiInput = innerTextField(wikiSearchBar);
		wikiDebounceTimer = new Timer(300, e -> fetchWikiResults());
		if (wikiInput != null)
		{
			wikiInput.setForeground(ACCENT_YELLOW);
			wikiInput.setCaretColor(ACCENT_YELLOW);
			wikiInput.getDocument().addDocumentListener(new javax.swing.event.DocumentListener()
			{
				@Override
				public void insertUpdate(javax.swing.event.DocumentEvent e)
				{
					wikiDebounceTimer.restart();
				}

				@Override
				public void removeUpdate(javax.swing.event.DocumentEvent e)
				{
					wikiDebounceTimer.restart();
				}

				@Override
				public void changedUpdate(javax.swing.event.DocumentEvent e)
				{
					wikiDebounceTimer.restart();
				}
			});
		}
		wikiSearchBar.addActionListener(e -> openWikiSearch(wikiSearchBar.getText()));

		JPanel wikiBody = new JPanel(new BorderLayout());
		wikiBody.setOpaque(false);
		wikiBody.add(wikiSearchBar, BorderLayout.NORTH);

		wikiResultsPanel.setLayout(new BoxLayout(wikiResultsPanel, BoxLayout.Y_AXIS));
		wikiResultsPanel.setOpaque(false);
		wikiBody.add(wikiResultsPanel, BorderLayout.CENTER);

		wikiCard.add(wikiBody, BorderLayout.CENTER);
		add(wikiCard, c);
		c.gridy++;

		// Item search card
		JPanel itemCard = cardPanel();
		itemCard.setLayout(new BorderLayout());

		JPanel itemHeader = new JPanel(new BorderLayout());
		itemHeader.setOpaque(false);
		itemHeader.add(headerLabel("Grand Exchange"), BorderLayout.WEST);
		itemCard.add(itemHeader, BorderLayout.NORTH);

		itemSearchBar = new IconTextField();
		itemSearchBar.setIcon(IconTextField.Icon.SEARCH);
		itemSearchBar.setPreferredSize(new java.awt.Dimension(0, 26));
		itemSearchBar.setMinimumSize(new java.awt.Dimension(0, 26));
		itemSearchBar.setMaximumSize(new java.awt.Dimension(Integer.MAX_VALUE, 26));
		itemSearchBar.setBackground(ColorScheme.DARK_GRAY_COLOR);
		itemSearchBar.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		JTextField itemInput = innerTextField(itemSearchBar);
		itemDebounceTimer = new Timer(200, e -> updateItemResults());
		if (itemInput != null)
		{
			itemInput.setForeground(ACCENT_YELLOW);
			itemInput.setCaretColor(ACCENT_YELLOW);
			itemInput.getDocument().addDocumentListener(new javax.swing.event.DocumentListener()
			{
				@Override
				public void insertUpdate(javax.swing.event.DocumentEvent e)
				{
					itemDebounceTimer.restart();
				}

				@Override
				public void removeUpdate(javax.swing.event.DocumentEvent e)
				{
					itemDebounceTimer.restart();
				}

				@Override
				public void changedUpdate(javax.swing.event.DocumentEvent e)
				{
					itemDebounceTimer.restart();
				}
			});
		}

		JPanel itemBody = new JPanel(new BorderLayout());
		itemBody.setOpaque(false);
		itemBody.add(itemSearchBar, BorderLayout.NORTH);

		itemResultsPanel.setLayout(new BoxLayout(itemResultsPanel, BoxLayout.Y_AXIS));
		itemResultsPanel.setOpaque(false);
		itemBody.add(itemResultsPanel, BorderLayout.CENTER);

		itemCard.add(itemBody, BorderLayout.CENTER);
		add(itemCard, c);
		c.gridy++;

		// Toggles card
		JPanel toggleCard = cardPanel();
		toggleCard.setLayout(new BorderLayout());
		toggleCard.add(headerLabel("Options"), BorderLayout.NORTH);

		JPanel toggleBody = new JPanel();
		toggleBody.setLayout(new BoxLayout(toggleBody, BoxLayout.Y_AXIS));
		toggleBody.setOpaque(false);
		toggleBody.setBorder(new EmptyBorder(4, 0, 0, 0));

		JButton overlayToggle = makeToggle("Show task overlay",
			config.showTaskOverlay(),
			v -> configManager.setConfiguration(CONFIG_GROUP, "showTaskOverlay", String.valueOf(v)));
		overlayToggle.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		toggleBody.add(overlayToggle);

		JButton highlightToggle = makeToggle("Highlight task monsters",
			config.highlightTaskMonsters(),
			v -> configManager.setConfiguration(CONFIG_GROUP, "highlightTaskMonsters", String.valueOf(v)));
		highlightToggle.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		toggleBody.add(highlightToggle);

		JButton npcMenuToggle = makeToggle("NPC 'Set as task' menu",
			config.npcSetTaskMenu(),
			v -> configManager.setConfiguration(CONFIG_GROUP, "npcSetTaskMenu", String.valueOf(v)));
		npcMenuToggle.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		toggleBody.add(npcMenuToggle);

		JLabel hint = new JLabel("Task and kill count sync automatically from the game");
		hint.setFont(FontManager.getRunescapeSmallFont());
		hint.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		hint.setAlignmentX(JPanel.LEFT_ALIGNMENT);
		hint.setBorder(new EmptyBorder(4, 0, 0, 0));
		toggleBody.add(hint);

		toggleCard.add(toggleBody, BorderLayout.CENTER);
		add(toggleCard, c);
		c.gridy++;

		try
		{
			java.awt.image.BufferedImage gem = javax.imageio.ImageIO.read(
				SlayerPanel.class.getResourceAsStream("/enchanted-gem.png"));
			if (gem != null)
			{
				JLabel gemLabel = new JLabel(new javax.swing.ImageIcon(
					ImageUtil.resizeImage(gem, 24, 28)));
				gemLabel.setAlignmentX(JPanel.CENTER_ALIGNMENT);
				gemLabel.setBorder(new EmptyBorder(4, 0, 0, 0));
				add(gemLabel, c);
				c.gridy++;
			}
		}
		catch (java.io.IOException ignored)
		{
		}

		JLabel footer = new JLabel("By Gienek z Pobitna", SwingConstants.CENTER);
		footer.setFont(FontManager.getRunescapeSmallFont());
		footer.setForeground(ACCENT_YELLOW);
		footer.setBorder(new EmptyBorder(6, 0, 2, 0));
		add(footer, c);
		c.gridy++;

		refreshTimer = new Timer(1000, e ->
		{
			refresh();
			updateClock();
			updatePing();
			updateXpLabels();
		});
		refreshTimer.start();
		refresh();
		updateClock();
		updatePing();
		updateXpLabels();

		priceItemsTimer = new Timer(60 * 60 * 1000, e -> loadPriceItems());
		priceItemsTimer.start();
		loadPriceItems();
	}

	public void shutdown()
	{
		if (refreshTimer != null)
		{
			refreshTimer.stop();
		}
		if (priceItemsTimer != null)
		{
			priceItemsTimer.stop();
		}
		if (wikiDebounceTimer != null)
		{
			wikiDebounceTimer.stop();
		}
		if (itemDebounceTimer != null)
		{
			itemDebounceTimer.stop();
		}
	}

	private void refresh()
	{
		// Static task identity - expensive refreshes (image, monster info) only
		// run when this changes, not on every kill counter tick
		String key = plugin.hasTask() ? plugin.getTaskName() + "|" + plugin.getTaskTotal()
			+ "|" + plugin.getTaskLocation() + "|" + plugin.getTaskMaster() : "";
		if (!key.equals(lastTaskKey))
		{
			lastTaskKey = key;
			updateTaskImage();
			updateTaskLabels();
			updateMonsterInfo();
		}
		else if (plugin.hasTask())
		{
			// still refresh kill counters cheaply
			updateTaskLabels();
		}

		int lootCount = plugin.getLootEntryCount();
		if (lootCount != lastLootCount)
		{
			lastLootCount = lootCount;
			rebuildLoot();
		}
	}

	private void updateTaskLabels()
	{
		if (!plugin.hasTask())
		{
			setLabelText(taskNameLabel, "No task");
			taskNameLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			setLabelText(killsLabel, "-");
			setLabelText(remainingLabel, "-");
			setLabelText(masterLabel, "");
			return;
		}
		setLabelText(taskNameLabel, plugin.getTaskName()
			+ (plugin.getTaskLocation().isEmpty() ? "" : " (" + plugin.getTaskLocation() + ")"));
		taskNameLabel.setForeground(plugin.isTaskComplete() ? Color.GREEN : ACCENT_YELLOW);
		if (plugin.getTaskTotal() >= 0)
		{
			setLabelText(killsLabel, "Kills: " + plugin.getTaskDone() + " / " + plugin.getTaskTotal());
			int remaining = plugin.getRemaining();
			setLabelText(remainingLabel, remaining == 0 ? "Remaining: 0 - go claim!" : "Remaining: " + remaining);
			remainingLabel.setForeground(remaining == 0 ? Color.GREEN : ACCENT_BLUE);
		}
		else
		{
			setLabelText(killsLabel, "Kills: " + plugin.getTaskDone());
			setLabelText(remainingLabel, "Total unknown");
		}
		setLabelText(masterLabel, plugin.getTaskMaster().isEmpty() ? "" : "Master: " + plugin.getTaskMaster());
	}

	private static void setLabelText(JLabel label, String text)
	{
		if (!label.getText().equals(text))
		{
			label.setText(text);
		}
	}

	private void updateTaskImage()
	{
		javax.swing.ImageIcon icon = null;
		List<String> candidates = new ArrayList<>();
		if (plugin.hasTask())
		{
			String taskName = plugin.getTaskName();
			candidates.add(taskName);
			if (taskName.endsWith("s"))
			{
				candidates.add(taskName.substring(0, taskName.length() - 1));
			}
			for (SlayerMonster m : plugin.getTaskMonsters())
			{
				candidates.add(m.name);
				if (m.name.endsWith("s"))
				{
					candidates.add(m.name.substring(0, m.name.length() - 1));
				}
			}
			for (String candidate : candidates)
			{
				icon = monsterImage(candidate);
				if (icon != null)
				{
					break;
				}
			}
			if (icon == null)
			{
				if (wikiImageCache.containsKey(taskName))
				{
					icon = wikiImageCache.get(taskName);
				}
				else if (!wikiImageMisses.contains(taskName))
				{
					fetchWikiTaskImage(taskName, candidates);
				}
			}
		}
		taskImageLabel.setIcon(icon);
		taskImageLabel.setVisible(icon != null);
	}

	private void fetchWikiTaskImage(String taskName, List<String> candidates)
	{
		if (!wikiImagePending.add(taskName))
		{
			return;
		}
		List<String> names = new ArrayList<>();
		for (String c : candidates)
		{
			if (!names.contains(c))
			{
				names.add(c);
			}
		}
		fetchWikiImage(taskName, names, 0);
	}

	private void fetchWikiImage(String taskName, List<String> names, int index)
	{
		if (index >= names.size())
		{
			wikiImageMisses.add(taskName);
			wikiImagePending.remove(taskName);
			return;
		}
		String title = URLEncoder.encode(names.get(index), StandardCharsets.UTF_8);
		String url = "https://oldschool.runescape.wiki/api.php?action=query&prop=pageimages"
			+ "&pithumbsize=96&redirects=1&format=json&formatversion=2&titles=" + title;
		httpClient.newCall(new Request.Builder().url(url)
			.header("User-Agent", "RuneLite/1.13.9")
			.build()).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, java.io.IOException e)
			{
				fetchWikiImage(taskName, names, index + 1);
			}

			@Override
			public void onResponse(Call call, Response response) throws java.io.IOException
			{
				String thumbUrl = null;
				try (ResponseBody ignored = response.body())
				{
					if (response.isSuccessful() && response.body() != null)
					{
						try
						{
							JsonObject json = new JsonParser().parse(response.body().string()).getAsJsonObject();
							JsonObject query = json.has("query") ? json.getAsJsonObject("query") : null;
							JsonArray pages = query != null && query.has("pages")
								? query.getAsJsonArray("pages") : null;
							if (pages != null && pages.size() > 0)
							{
								JsonObject page = pages.get(0).getAsJsonObject();
								JsonElement thumb = page.get("thumbnail");
								if (thumb != null && thumb.isJsonObject()
									&& thumb.getAsJsonObject().has("source"))
								{
									thumbUrl = thumb.getAsJsonObject().get("source").getAsString();
								}
							}
						}
						catch (Exception parseFailed)
						{
						}
					}
				}
				if (thumbUrl == null)
				{
					fetchWikiImage(taskName, names, index + 1);
					return;
				}
				httpClient.newCall(new Request.Builder().url(thumbUrl)
					.header("User-Agent", "RuneLite/1.13.9")
					.build()).enqueue(new Callback()
				{
					@Override
					public void onFailure(Call call, java.io.IOException e)
					{
						wikiImageMisses.add(taskName);
						wikiImagePending.remove(taskName);
					}

					@Override
					public void onResponse(Call call, Response imgResponse) throws java.io.IOException
					{
						javax.swing.ImageIcon icon = null;
						try (ResponseBody body = imgResponse.body())
						{
							if (imgResponse.isSuccessful() && body != null)
							{
								java.awt.image.BufferedImage raw = javax.imageio.ImageIO.read(body.byteStream());
								if (raw != null)
								{
									icon = new javax.swing.ImageIcon(ImageUtil.resizeImage(raw, 48, 48));
								}
							}
						}
						if (icon != null)
						{
							wikiImageCache.put(taskName, icon);
						}
						else
						{
							wikiImageMisses.add(taskName);
						}
						wikiImagePending.remove(taskName);
						if (icon != null)
						{
							javax.swing.ImageIcon finalIcon = icon;
							SwingUtilities.invokeLater(() ->
							{
								if (plugin.hasTask() && plugin.getTaskName().equals(taskName)
									&& taskImageLabel.getIcon() == null)
								{
									taskImageLabel.setIcon(finalIcon);
									taskImageLabel.setVisible(true);
								}
							});
						}
					}
				});
			}
		});
	}

	private javax.swing.ImageIcon monsterImage(String name)
	{
		if (name == null || name.isEmpty())
		{
			return null;
		}
		String key = name.toLowerCase();
		if (monsterImageCache.containsKey(key))
		{
			return monsterImageCache.get(key);
		}
		String file = "/images/monsters/" + key.replace(' ', '_') + ".png";
		try (java.io.InputStream in = SlayerPanel.class.getResourceAsStream(file))
		{
			if (in == null)
			{
				monsterImageCache.put(key, null);
				return null;
			}
			java.awt.image.BufferedImage raw = javax.imageio.ImageIO.read(in);
			if (raw == null)
			{
				monsterImageCache.put(key, null);
				return null;
			}
			javax.swing.ImageIcon icon = new javax.swing.ImageIcon(
				ImageUtil.resizeImage(raw, 48, 48));
			monsterImageCache.put(key, icon);
			return icon;
		}
		catch (java.io.IOException e)
		{
			monsterImageCache.put(key, null);
			return null;
		}
	}

	private void updateXpLabels()
	{
		xpGainedLabel.setText("Session: " + trimNumber(plugin.getSlayerXpGained()) + " XP");
		long perHour = plugin.getSlayerXpPerHour();
		xpRateLabel.setText(perHour > 0 ? "Rate: " + trimNumber(perHour) + " XP/hr" : "Rate: --");
	}

	private void updateMonsterInfo()
	{
		List<SlayerMonster> monsters = plugin.getTaskMonsters();
		if (monsters.isEmpty())
		{
			monsterNameLabel.setText(html(plugin.hasTask() ? plugin.getTaskName() : "-"));
			monsterNameLabel.setForeground(plugin.hasTask() ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
			statsLabel.setText("No database entry - use Wiki button");
			attackLabel.setText("-");
			slayerLabel.setText("-");
			weaknessLabel.setText("-");
			styleLabel.setText("-");
			needsLabel.setText("-");
			locationLabel.setText("-");
			return;
		}

		SlayerMonster m = monsters.get(0);
		monsterNameLabel.setText(html(m.name + (monsters.size() > 1 ? " (" + monsters.size() + " variants)" : "")));
		monsterNameLabel.setForeground(Color.WHITE);
		statsLabel.setText(html(String.format(
			"Combat %d | HP %d | Max hit %d | %s",
			m.cb, m.hp, m.mh, capitalize(m.at))));
		attackLabel.setText(html(String.format(
			"Atk %d | Str %d | Def %d | Mage %d | Range %d",
			m.att, m.str, m.def, m.mag, m.rng)));
		slayerLabel.setText(html(String.format(
			"Slayer level %d | %s XP each",
			m.sl, trimNumber(m.sx))));

		JsonObject override = plugin.getMonsterOverride();
		JsonObject wikiInfo = wikiMonsterInfo(m);
		weaknessLabel.setText(html("Weakness: " + or(field(override, "weakness"), field(wikiInfo, "weakness"), "- (see Wiki)")));
		styleLabel.setText(html("Style: " + or(field(override, "style"), field(wikiInfo, "attackStyle"), "- (see Wiki)")));
		needsLabel.setText(html("Needs: " + or(field(override, "needs"), "- (see Wiki)")));
		locationLabel.setText(html("Location: " + or(field(override, "location"), field(wikiInfo, "location"), "- (see Wiki)")));
	}

	private static String field(JsonObject obj, String key)
	{
		if (obj == null || !obj.has(key) || obj.get(key).isJsonNull())
		{
			return null;
		}
		String value = obj.get(key).getAsString().trim();
		return value.isEmpty() || "-".equals(value) ? null : value;
	}

	private static String or(String... values)
	{
		for (String value : values)
		{
			if (value != null)
			{
				return value;
			}
		}
		return "-";
	}

	private JsonObject wikiMonsterInfo(SlayerMonster monster)
	{
		if (monster.wiki == null || monster.wiki.isEmpty())
		{
			return null;
		}
		if (wikiInfoCache.containsKey(monster.wiki))
		{
			return wikiInfoCache.get(monster.wiki);
		}
		if (wikiInfoPending.add(monster.wiki))
		{
			fetchWikiMonsterInfo(monster.wiki);
		}
		return null;
	}

	private void fetchWikiMonsterInfo(String wikiUrl)
	{
		int wIndex = wikiUrl.lastIndexOf("/w/");
		String title = wIndex >= 0 ? wikiUrl.substring(wIndex + 3) : wikiUrl;
		int hash = title.indexOf('#');
		if (hash >= 0)
		{
			title = title.substring(0, hash);
		}
		try
		{
			title = java.net.URLDecoder.decode(title, StandardCharsets.UTF_8.name());
		}
		catch (java.io.UnsupportedEncodingException ignored)
		{
		}
		String url = "https://oldschool.runescape.wiki/api.php?action=parse&prop=wikitext"
			+ "&format=json&formatversion=2&redirects=1&page=" + URLEncoder.encode(title, StandardCharsets.UTF_8);
		httpClient.newCall(new Request.Builder().url(url)
			.header("User-Agent", "RuneLite/1.13.9")
			.build()).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, java.io.IOException e)
			{
				wikiInfoCache.put(wikiUrl, new JsonObject());
				wikiInfoPending.remove(wikiUrl);
			}

			@Override
			public void onResponse(Call call, Response response) throws java.io.IOException
			{
				JsonObject info = new JsonObject();
				try (ResponseBody body = response.body())
				{
					if (response.isSuccessful() && body != null)
					{
						try
						{
							JsonObject json = new JsonParser().parse(body.string()).getAsJsonObject();
							JsonObject parse = json.has("parse") ? json.getAsJsonObject("parse") : null;
							if (parse != null && parse.has("wikitext"))
							{
								info = parseWikiMonsterInfo(parse.get("wikitext").getAsString());
							}
						}
						catch (Exception ignored)
						{
						}
					}
				}
				wikiInfoCache.put(wikiUrl, info);
				wikiInfoPending.remove(wikiUrl);
				SwingUtilities.invokeLater(SlayerPanel.this::updateMonsterInfo);
			}
		});
	}

	private static JsonObject parseWikiMonsterInfo(String wikitext)
	{
		JsonObject info = new JsonObject();
		Map<String, String> fields = new HashMap<>();

		// Parse {{Infobox Monster ... }} fields
		boolean inInfobox = false;
		for (String line : wikitext.split("\n"))
		{
			String trimmed = line.trim();
			if (!inInfobox)
			{
				if (trimmed.startsWith("{{Infobox Monster"))
				{
					inInfobox = true;
				}
				continue;
			}
			if (trimmed.startsWith("}}"))
			{
				break;
			}
			if (!trimmed.startsWith("|"))
			{
				continue;
			}
			int eq = trimmed.indexOf('=');
			if (eq < 0)
			{
				continue;
			}
			String key = trimmed.substring(1, eq).trim().toLowerCase();
			// strip version suffixes like "attack style1" -> "attack style"
			key = key.replaceAll("\\d+$", "");
			if (!fields.containsKey(key))
			{
				fields.put(key, cleanWikiValue(trimmed.substring(eq + 1)));
			}
		}

		// Weapon-style weakness from lowest defensive bonus
		String[] bonusKeys = {"dstab", "dslash", "dcrush", "dmagic", "dlight"};
		String[] bonusNames = {"Stab", "Slash", "Crush", "Magic", "Light"};
		int best = Integer.MAX_VALUE;
		List<String> weakStyles = new ArrayList<>();
		for (int i = 0; i < bonusKeys.length; i++)
		{
			String raw = fields.get(bonusKeys[i]);
			if (raw == null)
			{
				continue;
			}
			try
			{
				int val = Integer.parseInt(raw.replaceAll("[^0-9-]", ""));
				if (val < best)
				{
					best = val;
					weakStyles.clear();
					weakStyles.add(bonusNames[i]);
				}
				else if (val == best)
				{
					weakStyles.add(bonusNames[i]);
				}
			}
			catch (NumberFormatException ignored)
			{
			}
		}

		List<String> weaknessParts = new ArrayList<>();
		if (!weakStyles.isEmpty() && best != 0)
		{
			weaknessParts.add(String.join("/", weakStyles));
		}
		String elemType = fields.get("elementalweaknesstype");
		String elemPct = fields.get("elementalweaknesspercent");
		if (elemType != null && !elemType.isEmpty() && elemPct != null && !"0".equals(elemPct))
		{
			weaknessParts.add("weak to " + elemType + " (" + elemPct + "%)");
		}
		if (!weaknessParts.isEmpty())
		{
			info.addProperty("weakness", String.join(" + ", weaknessParts));
		}

		String attackStyle = fields.get("attack style");
		if (attackStyle != null && !attackStyle.isEmpty())
		{
			info.addProperty("attackStyle", "Uses " + attackStyle);
		}

		// Locations from {{LocLine|location = ...}} entries
		List<String> locations = new ArrayList<>();
		java.util.regex.Matcher locMatcher = java.util.regex.Pattern
			.compile("(?m)^\\|location\\s*=\\s*([^\\n]+)").matcher(wikitext);
		while (locMatcher.find() && locations.size() < 4)
		{
			String loc = cleanWikiValue(locMatcher.group(1));
			if (!loc.isEmpty() && !locations.contains(loc))
			{
				locations.add(loc);
			}
		}
		if (!locations.isEmpty())
		{
			int total = 0;
			java.util.regex.Matcher countMatcher = java.util.regex.Pattern
				.compile("(?m)^\\|location\\s*=").matcher(wikitext);
			while (countMatcher.find())
			{
				total++;
			}
			String locText = String.join(", ", locations);
			if (total > locations.size())
			{
				locText += " +" + (total - locations.size()) + " more";
			}
			info.addProperty("location", locText);
		}

		return info;
	}

	private static String cleanWikiValue(String raw)
	{
		String value = raw;
		// strip html comments
		value = value.replaceAll("<!--.*?-->", "");
		// strip templates {{...}} (twice to handle one level of nesting)
		value = value.replaceAll("\\{\\{[^}]*\\}\\}", "");
		value = value.replaceAll("\\{\\{[^}]*\\}\\}", "");
		// [[link|text]] -> text, [[link]] -> link
		value = value.replaceAll("\\[\\[([^]|]*)\\|([^]]*)\\]\\]", "$2");
		value = value.replaceAll("\\[\\[([^]]*)\\]\\]", "$1");
		value = value.replaceAll("'{2,}", "");
		return value.trim();
	}

	private void rebuildLoot()
	{
		lootListPanel.removeAll();
		GridBagConstraints c = new GridBagConstraints();
		c.fill = GridBagConstraints.HORIZONTAL;
		c.weightx = 1;

		List<SlayerPlugin.LootEntry> entries = plugin.getLootEntries();
		if (entries.isEmpty())
		{
			JLabel empty = new JLabel("No loot recorded yet");
			empty.setFont(FontManager.getRunescapeSmallFont());
			empty.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			empty.setBorder(new EmptyBorder(4, 4, 4, 4));
			lootListPanel.add(empty, c);
		}
		else
		{
			// Group kills by task first (current task on top, older tasks = history)
			Map<String, List<SlayerPlugin.LootEntry>> byTask = new LinkedHashMap<>();
			for (SlayerPlugin.LootEntry entry : entries)
			{
				String task = entry.task == null || entry.task.isEmpty() ? "Unknown task" : entry.task;
				byTask.computeIfAbsent(task, k -> new ArrayList<>()).add(entry);
			}

			// Current task first, then history in order of most recent kill
			String currentTask = plugin.getLootTaskName();
			List<String> taskOrder = new ArrayList<>(byTask.keySet());
			taskOrder.remove(currentTask);
			if (byTask.containsKey(currentTask))
			{
				taskOrder.add(0, currentTask);
			}
			// Drop expand state for tasks that no longer have loot
			expandedHistoryTasks.retainAll(byTask.keySet());

			int row = 0;
			boolean firstTask = true;
			for (String task : taskOrder)
			{
				List<SlayerPlugin.LootEntry> taskEntries = byTask.get(task);

				// Task header: name + kills + total GE value
				long taskValue = 0;
				for (SlayerPlugin.LootEntry entry : taskEntries)
				{
					for (SlayerPlugin.LootItem item : entry.items)
					{
						taskValue += (long) item.qty * item.price;
					}
				}
				String headerText = task + "  -  " + taskEntries.size() + " kills"
					+ (taskValue > 0 ? "  -  " + formatGp(taskValue) + " gp" : "");
				boolean isCurrent = task.equals(currentTask);
				boolean expanded = isCurrent || expandedHistoryTasks.contains(task);
				JLabel taskHeader = new JLabel(headerText + (isCurrent || expanded ? "  [v]" : "  [>]"));
				taskHeader.setFont(FontManager.getRunescapeSmallFont());
				taskHeader.setForeground(isCurrent ? ACCENT_YELLOW : ColorScheme.LIGHT_GRAY_COLOR);
				taskHeader.setBorder(new EmptyBorder(firstTask ? 2 : 10, 4, expanded ? 4 : 2, 4));
				if (!isCurrent)
				{
					taskHeader.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
					taskHeader.setToolTipText("Click to " + (expanded ? "hide" : "show") + " loot from this task");
					taskHeader.addMouseListener(new java.awt.event.MouseAdapter()
					{
						@Override
						public void mouseClicked(java.awt.event.MouseEvent e)
						{
							if (!expandedHistoryTasks.remove(task))
							{
								expandedHistoryTasks.add(task);
							}
							rebuildLoot();
						}
					});
				}
				c.gridy = row++;
				c.insets = new Insets(0, 0, 0, 0);
				lootListPanel.add(taskHeader, c);
				firstTask = false;

				// Collapsed history tasks get a single summary line - no item boxes
				if (!expanded)
				{
					continue;
				}

				// Group this task's kills by NPC name
				Map<String, Map<Integer, SlayerPlugin.LootItem>> grouped = new LinkedHashMap<>();
				Map<String, Integer> killCounts = new HashMap<>();
				for (SlayerPlugin.LootEntry entry : taskEntries)
				{
					String npc = entry.npc == null || entry.npc.isEmpty() ? "Unknown" : entry.npc;
					Map<Integer, SlayerPlugin.LootItem> items =
						grouped.computeIfAbsent(npc, k -> new LinkedHashMap<>());
					killCounts.merge(npc, 1, Integer::sum);
					for (SlayerPlugin.LootItem item : entry.items)
					{
						SlayerPlugin.LootItem agg = items.get(item.id);
						if (agg == null)
						{
							agg = new SlayerPlugin.LootItem();
							agg.id = item.id;
							agg.name = item.name;
							agg.price = item.price;
							items.put(item.id, agg);
						}
						agg.qty += item.qty;
					}
				}

				for (Map.Entry<String, Map<Integer, SlayerPlugin.LootItem>> group : grouped.entrySet())
				{
					c.gridy = row++;
					c.insets = new Insets(0, 0, 4, 0);
					lootListPanel.add(createLootBox(group.getKey(), killCounts.get(group.getKey()), group.getValue()), c);
				}
			}
		}
		c.gridy = 9999;
		c.weighty = 1;
		c.insets = new Insets(0, 0, 0, 0);
		lootListPanel.add(Box.createGlue(), c);
		lootListPanel.revalidate();
		lootListPanel.repaint();
	}

	private JPanel createLootBox(String npcName, int kills, Map<Integer, SlayerPlugin.LootItem> items)
	{
		JPanel box = new JPanel(new BorderLayout(0, 1));
		box.setBackground(new Color(40, 40, 40));
		box.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(new Color(75, 75, 75)),
			new EmptyBorder(0, 0, 4, 0)));

		// Title bar like LootTrackerBox: name + "x N" + total GE price on the right
		JPanel titleBar = new JPanel();
		titleBar.setLayout(new BoxLayout(titleBar, BoxLayout.X_AXIS));
		titleBar.setBorder(new EmptyBorder(6, 7, 6, 7));
		titleBar.setBackground(new Color(30, 30, 30));

		JLabel titleLabel = new JLabel(npcName);
		titleLabel.setFont(FontManager.getRunescapeSmallFont());
		titleLabel.setForeground(Color.WHITE);
		titleBar.add(titleLabel);

		titleBar.add(Box.createRigidArea(new Dimension(5, 0)));

		JLabel killsLabel = new JLabel(kills > 1 ? "x " + kills : "");
		killsLabel.setFont(FontManager.getRunescapeSmallFont());
		killsLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		titleBar.add(killsLabel);

		titleBar.add(Box.createHorizontalGlue());

		long boxValue = items.values().stream()
			.mapToLong(i -> (long) i.qty * i.price)
			.sum();
		JLabel priceLabel = new JLabel(boxValue > 0 ? formatGp(boxValue) : "");
		priceLabel.setFont(FontManager.getRunescapeSmallFont());
		priceLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		titleBar.add(priceLabel);

		box.add(titleBar, BorderLayout.NORTH);

		// Items grid, sorted by total value desc, 5 per row
		List<SlayerPlugin.LootItem> sorted = new ArrayList<>(items.values());
		sorted.sort(Comparator.comparingLong((SlayerPlugin.LootItem i) -> (long) i.qty * i.price).reversed());

		int rows = (sorted.size() + LOOT_COLS - 1) / LOOT_COLS;
		JPanel grid = new JPanel(new java.awt.GridLayout(rows, LOOT_COLS, 1, 1));
		grid.setBackground(new Color(40, 40, 40));
		grid.setOpaque(true);
		grid.setBorder(new EmptyBorder(5, 5, 5, 5));
		for (SlayerPlugin.LootItem item : sorted)
		{
			grid.add(createLootItemBox(item));
		}
		box.add(grid, BorderLayout.CENTER);
		return box;
	}

	private JPanel createLootItemBox(SlayerPlugin.LootItem item)
	{
		JPanel cell = new JPanel();
		cell.setLayout(new BoxLayout(cell, BoxLayout.Y_AXIS));
		cell.setOpaque(false);

		String itemName = item.name == null || item.name.isEmpty()
			? "Item " + item.id : item.name;
		long totalPrice = (long) item.qty * item.price;

		JLabel icon = new JLabel();
		icon.setAlignmentX(JPanel.CENTER_ALIGNMENT);
		itemManager.getImage(item.id).addTo(icon);
		String tip = itemName + (item.qty > 1 ? " x" + item.qty : "");
		if (item.price > 0)
		{
			tip += " - " + formatGp(item.price) + " gp each";
		}
		icon.setToolTipText(tip);
		if (totalPrice >= RARE_DROP_GP)
		{
			icon.setBorder(BorderFactory.createLineBorder(ACCENT_YELLOW));
		}

		JLabel qtyLabel = new JLabel(item.qty > 1 ? "x" + item.qty : "");
		qtyLabel.setFont(FontManager.getRunescapeSmallFont());
		qtyLabel.setForeground(Color.WHITE);
		qtyLabel.setAlignmentX(JPanel.CENTER_ALIGNMENT);

		cell.add(icon);
		cell.add(qtyLabel);
		return cell;
	}

	private static String formatGp(long value)
	{
		return SlayerPlugin.formatAmount(value);
	}

	private static class LootListPanel extends JPanel
	{
		LootListPanel()
		{
			super(new GridBagLayout());
			setOpaque(false);
		}
	}

	private void updateClock()
	{
		clockLabel.setText(java.time.LocalTime.now().format(CLOCK_FORMAT));
	}

	private void updatePing()
	{
		int value = plugin.getPing();
		if (value < 0)
		{
			pingLabel.setText("Ping: --");
			pingLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		}
		else
		{
			pingLabel.setText("Ping: " + value + " ms");
			pingLabel.setForeground(value < 80 ? new Color(80, 220, 100)
				: value < 150 ? ACCENT_YELLOW : new Color(230, 80, 80));
		}
	}

	private static String html(String text)
	{
		String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
		return "<html><div style='width:160px'>" + escaped + "</div></html>";
	}

	private static String capitalize(String s)
	{
		if (s == null || s.isEmpty())
		{
			return "-";
		}
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private static String trimNumber(double d)
	{
		if (d == Math.floor(d))
		{
			return Long.toString((long) d);
		}
		return Double.toString(d);
	}

	private static JTextField innerTextField(IconTextField field)
	{
		for (java.awt.Component component : field.getComponents())
		{
			if (component instanceof FlatTextField)
			{
				return ((FlatTextField) component).getTextField();
			}
		}
		return null;
	}

	private void loadPriceItems()
	{
		if (priceItemsLoading || System.currentTimeMillis() - priceItemsLoadedAt < 24 * 60 * 60 * 1000)
		{
			return;
		}
		priceItemsLoading = true;

		Request request = new Request.Builder()
			.url("https://prices.runescape.wiki/api/v1/osrs/mapping")
			.header("User-Agent", "Gienek Slayer Helper - RuneLite plugin")
			.build();
		httpClient.newCall(request).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, java.io.IOException e)
			{
				priceItemsLoading = false;
			}

			@Override
			public void onResponse(Call call, Response response) throws java.io.IOException
			{
				try (response)
				{
					priceItemsLoading = false;
					if (!response.isSuccessful() || response.body() == null)
					{
						return;
					}
					JsonArray data;
					try (java.io.Reader reader = response.body().charStream())
					{
						data = gson.fromJson(reader, JsonArray.class);
					}
					catch (Exception e)
					{
						return;
					}
					if (data == null)
					{
						return;
					}
					List<JsonObject> loaded = new ArrayList<>(data.size());
					for (JsonElement element : data)
					{
						JsonObject item = element.getAsJsonObject();
						if (item.has("name") && item.has("id"))
						{
							JsonObject entry = new JsonObject();
							entry.addProperty("id", item.get("id").getAsInt());
							entry.addProperty("name", item.get("name").getAsString());
							loaded.add(entry);
						}
					}
					// Atomic swap - updateItemResults iterates this on the EDT
					priceItems = loaded;
					priceItemsLoadedAt = System.currentTimeMillis();
					SwingUtilities.invokeLater(SlayerPanel.this::updateItemResults);
				}
			}
		});
	}

	private void updateItemResults()
	{
		itemResultsPanel.removeAll();

		String query = itemSearchBar.getText().trim().toLowerCase(java.util.Locale.ROOT);
		if (query.isEmpty())
		{
			itemResultsPanel.revalidate();
			itemResultsPanel.repaint();
			return;
		}

		if (priceItemsLoadedAt == 0)
		{
			JLabel loading = new JLabel(priceItemsLoading ? "Loading items..." : "Item list unavailable",
				SwingConstants.CENTER);
			loading.setFont(FontManager.getRunescapeSmallFont());
			loading.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			loading.setBorder(new EmptyBorder(4, 0, 4, 0));
			itemResultsPanel.add(loading);
			itemResultsPanel.add(Box.createVerticalGlue());
			itemResultsPanel.revalidate();
			itemResultsPanel.repaint();
			return;
		}

		int shown = 0;
		for (JsonObject item : priceItems)
		{
			if (!item.get("name").getAsString().toLowerCase(java.util.Locale.ROOT).contains(query))
			{
				continue;
			}
			if (shown++ >= 8)
			{
				break;
			}
			itemResultsPanel.add(createItemRow(item));
		}

		if (shown == 0)
		{
			JLabel none = new JLabel("No items found", SwingConstants.CENTER);
			none.setFont(FontManager.getRunescapeSmallFont());
			none.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			none.setBorder(new EmptyBorder(4, 0, 4, 0));
			itemResultsPanel.add(none);
		}
		itemResultsPanel.add(Box.createVerticalGlue());
		itemResultsPanel.revalidate();
		itemResultsPanel.repaint();
	}

	private JPanel createItemRow(JsonObject item)
	{
		int id = item.get("id").getAsInt();
		String name = item.get("name").getAsString();

		JPanel row = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 2));
		row.setOpaque(false);
		row.setBorder(new EmptyBorder(1, 4, 1, 4));

		JLabel icon = new JLabel();
		itemManager.getImage(id).addTo(icon);
		JLabel nameLabel = new JLabel(name);
		nameLabel.setFont(FontManager.getRunescapeSmallFont());
		nameLabel.setForeground(Color.WHITE);
		row.add(icon);
		row.add(nameLabel);

		java.awt.event.MouseAdapter clickListener = new java.awt.event.MouseAdapter()
		{
			@Override
			public void mouseClicked(java.awt.event.MouseEvent e)
			{
				if (e.getClickCount() == 1)
				{
					openItemPage(id);
				}
			}
		};
		row.addMouseListener(clickListener);
		nameLabel.addMouseListener(clickListener);
		icon.addMouseListener(clickListener);
		return row;
	}

	private void openItemPage(int itemId)
	{
		LinkBrowser.browse("https://prices.runescape.wiki/osrs/item/" + itemId);
	}

	private void fetchWikiResults()
	{
		String query = wikiSearchBar.getText().trim();
		wikiResultsPanel.removeAll();
		if (query.isEmpty())
		{
			wikiResultsPanel.revalidate();
			wikiResultsPanel.repaint();
			return;
		}

		String url = "https://oldschool.runescape.wiki/api.php?action=opensearch&search="
			+ URLEncoder.encode(query, StandardCharsets.UTF_8)
			+ "&limit=8&namespace=0&format=json";

		httpClient.newCall(new Request.Builder().url(url)
			.header("User-Agent", "RuneLite/1.13.9")
			.build()).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, java.io.IOException e)
			{
			}

			@Override
			public void onResponse(Call call, Response response) throws java.io.IOException
			{
				try (response)
				{
					if (!response.isSuccessful() || response.body() == null)
					{
						return;
					}
					JsonArray data;
					try (java.io.Reader reader = response.body().charStream())
					{
						data = gson.fromJson(reader, JsonArray.class);
					}
					catch (Exception e)
					{
						return;
					}
					if (data == null || data.size() < 4)
					{
						return;
					}
					JsonArray titles;
					JsonArray urls;
					try
					{
						titles = data.get(1).getAsJsonArray();
						urls = data.get(3).getAsJsonArray();
					}
					catch (Exception e)
					{
						return;
					}
					SwingUtilities.invokeLater(() ->
					{
						// Ignore stale responses if the query changed while in flight
						if (wikiSearchBar.getText().trim().equals(query))
						{
							showWikiResults(titles, urls);
						}
					});
				}
			}
		});
	}

	private void showWikiResults(JsonArray titles, JsonArray urls)
	{
		wikiResultsPanel.removeAll();

		if (titles.size() == 0)
		{
			JLabel none = new JLabel("No results found", SwingConstants.CENTER);
			none.setFont(FontManager.getRunescapeSmallFont());
			none.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			none.setBorder(new EmptyBorder(4, 0, 4, 0));
			wikiResultsPanel.add(none);
		}
		else
		{
			int count = Math.min(titles.size(), urls.size());
			for (int i = 0; i < count; i++)
			{
				String title = titles.get(i).getAsString();
				String url = urls.get(i).getAsString();
				wikiResultsPanel.add(createWikiRow(title, url));
			}
		}
		wikiResultsPanel.add(Box.createVerticalGlue());
		wikiResultsPanel.revalidate();
		wikiResultsPanel.repaint();
	}

	private JPanel createWikiRow(String title, String url)
	{
		JPanel row = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 2));
		row.setOpaque(false);
		row.setBorder(new EmptyBorder(1, 4, 1, 4));

		JLabel label = new JLabel(title);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(Color.WHITE);
		row.add(label);

		java.awt.event.MouseAdapter clickListener = new java.awt.event.MouseAdapter()
		{
			@Override
			public void mouseClicked(java.awt.event.MouseEvent e)
			{
				if (e.getClickCount() == 1)
				{
					LinkBrowser.browse(url);
				}
			}
		};
		row.addMouseListener(clickListener);
		label.addMouseListener(clickListener);
		return row;
	}

	private void openWikiSearch(String query)
	{
		String text = query.trim();
		if (text.isEmpty())
		{
			return;
		}

		String url = "https://oldschool.runescape.wiki/w/Special:Search?search="
			+ URLEncoder.encode(text, StandardCharsets.UTF_8);
		LinkBrowser.browse(url);
	}

	private JPanel cardPanel()
	{
		JPanel panel = new JPanel(new BorderLayout());
		panel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		panel.setBorder(new EmptyBorder(6, 8, 6, 8));
		return panel;
	}

	private static JLabel headerLabel(String text)
	{
		JLabel label = new JLabel(text.toUpperCase());
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		return label;
	}

	private JButton makeToggle(String label, boolean selected, Consumer<Boolean> onChange)
	{
		JButton button = new JButton();
		button.setFont(FontManager.getRunescapeSmallFont());
		button.setOpaque(false);
		button.setBorderPainted(false);
		button.setContentAreaFilled(false);
		button.setFocusPainted(false);
		button.setHorizontalAlignment(SwingConstants.LEFT);
		button.putClientProperty("slayerToggle", selected);
		refreshToggle(button, label);
		button.addActionListener(e ->
		{
			boolean now = !(Boolean) button.getClientProperty("slayerToggle");
			button.putClientProperty("slayerToggle", now);
			refreshToggle(button, label);
			onChange.accept(now);
		});
		return button;
	}

	private static void refreshToggle(JButton button, String label)
	{
		boolean on = (Boolean) button.getClientProperty("slayerToggle");
		button.setText((on ? "[x] " : "[ ] ") + label);
		button.setForeground(on ? ACCENT_YELLOW : ColorScheme.LIGHT_GRAY_COLOR);
	}

	private static JLabel fieldLabel(String text)
	{
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		return label;
	}

	private static JTextField styledField(String hint)
	{
		JTextField field = new JTextField();
		field.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		field.setForeground(Color.WHITE);
		field.setCaretColor(ACCENT_YELLOW);
		field.setToolTipText(hint);
		return field;
	}

	private static JButton smallButton(String text)
	{
		JButton button = new JButton(text);
		button.setFont(FontManager.getRunescapeSmallFont());
		button.setForeground(ACCENT_YELLOW);
		button.setBackground(ColorScheme.DARK_GRAY_COLOR);
		button.setOpaque(true);
		button.setMargin(new Insets(2, 8, 2, 8));
		button.setFocusPainted(false);
		button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		return button;
	}
}

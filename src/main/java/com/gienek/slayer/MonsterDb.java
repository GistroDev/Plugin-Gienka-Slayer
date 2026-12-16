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
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Singleton
public class MonsterDb
{
	private final Gson gson;

	private final List<SlayerMonster> monsters = new ArrayList<>();
	private final Map<String, List<SlayerMonster>> byKey = new HashMap<>();
	private final Map<String, JsonObject> overrides = new HashMap<>();

	@Inject
	MonsterDb(Gson gson)
	{
		this.gson = gson;
	}

	public void load()
	{
		monsters.clear();
		byKey.clear();
		try (InputStream in = MonsterDb.class.getResourceAsStream("/slayer_monsters.json"))
		{
			if (in == null)
			{
				log.warn("slayer_monsters.json not found");
				return;
			}
			JsonArray array = gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonArray.class);
			for (JsonElement element : array)
			{
				JsonObject obj = element.getAsJsonObject();
				SlayerMonster monster = new SlayerMonster();
				monster.id = obj.get("id").getAsInt();
				monster.name = obj.get("name").getAsString();
				monster.cb = getInt(obj, "cb");
				monster.hp = getInt(obj, "hp");
				monster.mh = getInt(obj, "mh");
				monster.spd = getInt(obj, "spd");
				monster.at = getString(obj, "at");
				monster.cats = new ArrayList<>();
				if (obj.has("cats"))
				{
					for (JsonElement cat : obj.getAsJsonArray("cats"))
					{
						monster.cats.add(cat.getAsString());
					}
				}
				monster.sl = getInt(obj, "sl");
				monster.sx = obj.has("sx") ? obj.get("sx").getAsDouble() : 0;
				monster.att = getInt(obj, "att");
				monster.str = getInt(obj, "str");
				monster.def = getInt(obj, "def");
				monster.mag = getInt(obj, "mag");
				monster.rng = getInt(obj, "rng");
				monster.wiki = getString(obj, "wiki");
				monsters.add(monster);
				index(monster.name, monster);
				for (String cat : monster.cats)
				{
					index(cat, monster);
				}
			}
		}
		catch (Exception e)
		{
			log.warn("Failed to load slayer monster database", e);
		}

		try (InputStream in = MonsterDb.class.getResourceAsStream("/slayer_overrides.json"))
		{
			if (in != null)
			{
				JsonObject obj = gson.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
				for (Map.Entry<String, JsonElement> entry : obj.entrySet())
				{
					overrides.put(normalizeKey(entry.getKey()), entry.getValue().getAsJsonObject());
				}
			}
		}
		catch (Exception e)
		{
			log.warn("Failed to load slayer overrides", e);
		}

		log.debug("Loaded {} slayer monsters", monsters.size());
	}

	private void index(String text, SlayerMonster monster)
	{
		byKey.computeIfAbsent(normalizeKey(text), k -> new ArrayList<>()).add(monster);
	}

	/**
	 * Normalize a monster/task name for matching: lowercase, strip punctuation,
	 * and singularize the last word so "Aberrant spectres" matches "Aberrant spectre".
	 */
	public static String normalizeKey(String text)
	{
		if (text == null)
		{
			return "";
		}
		String cleaned = text.toLowerCase().replaceAll("[^a-z0-9' ]", " ").replaceAll("\\s+", " ").trim();
		if (cleaned.isEmpty())
		{
			return "";
		}
		int lastSpace = cleaned.lastIndexOf(' ');
		String head = lastSpace >= 0 ? cleaned.substring(0, lastSpace + 1) : "";
		String last = lastSpace >= 0 ? cleaned.substring(lastSpace + 1) : cleaned;
		return head + singularize(last);
	}

	private static String singularize(String word)
	{
		if (word.endsWith("ies") && word.length() > 3)
		{
			return word.substring(0, word.length() - 3) + "y";
		}
		if (word.endsWith("ves") && word.length() > 3)
		{
			return word.substring(0, word.length() - 3) + "f";
		}
		if (word.endsWith("s") && !word.endsWith("ss") && word.length() > 1)
		{
			return word.substring(0, word.length() - 1);
		}
		return word;
	}

	/**
	 * Resolve a slayer task string into the set of normalized keys that count as kills,
	 * plus the set of NPC ids that should be highlighted. Keys include every indexed
	 * name/category of every matched monster, so kill messages and NPC names that
	 * differ slightly from the task text still match.
	 */
	public TaskMatch resolveTask(String taskText)
	{
		TaskMatch match = new TaskMatch();
		match.taskKey = normalizeKey(taskText);
		match.keys.add(match.taskKey);

		List<SlayerMonster> found = byKey.get(match.taskKey);
		if (found != null)
		{
			Set<Integer> seenIds = new HashSet<>();
			for (SlayerMonster monster : found)
			{
				if (seenIds.add(monster.id))
				{
					match.monsters.add(monster);
					match.npcIds.add(monster.id);
				}
				match.keys.add(normalizeKey(monster.name));
				for (String cat : monster.cats)
				{
					match.keys.add(normalizeKey(cat));
				}
			}
		}
		return match;
	}

	public boolean countsAsKill(TaskMatch match, String killName)
	{
		String key = normalizeKey(killName);
		if (match.keys.contains(key))
		{
			return true;
		}
		List<SlayerMonster> named = byKey.get(key);
		if (named != null)
		{
			for (SlayerMonster monster : named)
			{
				for (SlayerMonster taskMonster : match.monsters)
				{
					if (monster.id == taskMonster.id)
					{
						return true;
					}
				}
			}
		}
		return false;
	}

	public JsonObject getOverride(TaskMatch match)
	{
		if (match == null)
		{
			return null;
		}
		for (SlayerMonster monster : match.monsters)
		{
			for (String cat : monster.cats)
			{
				JsonObject override = overrides.get(normalizeKey(cat));
				if (override != null)
				{
					return override;
				}
			}
			JsonObject override = overrides.get(normalizeKey(monster.name));
			if (override != null)
			{
				return override;
			}
		}
		return overrides.get(match.taskKey);
	}

	private static int getInt(JsonObject obj, String key)
	{
		return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsInt() : 0;
	}

	private static String getString(JsonObject obj, String key)
	{
		return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : "";
	}

	public static class TaskMatch
	{
		public final Set<String> keys = new HashSet<>();
		public final Set<Integer> npcIds = new HashSet<>();
		public final List<SlayerMonster> monsters = new ArrayList<>();
		public String taskKey = "";
	}
}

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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import org.junit.Before;
import org.junit.Test;

public class MonsterDbTest
{
	private MonsterDb db;

	@Before
	public void setUp()
	{
		db = new MonsterDb(new Gson());
		db.load();
	}

	@Test
	public void normalizesPlurals()
	{
		assertEquals(MonsterDb.normalizeKey("Aberrant spectres"), MonsterDb.normalizeKey("Aberrant spectre"));
		assertEquals(MonsterDb.normalizeKey("Banshees"), MonsterDb.normalizeKey("Banshee"));
		assertEquals(MonsterDb.normalizeKey("Wolves"), MonsterDb.normalizeKey("Wolf"));
		assertEquals(MonsterDb.normalizeKey("Cave slimes"), MonsterDb.normalizeKey("Cave slime"));
	}

	@Test
	public void resolvesKnownTask()
	{
		MonsterDb.TaskMatch match = db.resolveTask("Aberrant spectres");
		assertFalse(match.monsters.isEmpty());
		assertTrue(db.countsAsKill(match, "Aberrant spectre"));
		assertFalse(db.countsAsKill(match, "Cow"));
		assertFalse(db.countsAsKill(match, "Bloodveld"));
	}

	@Test
	public void resolvesUnknownTaskByName()
	{
		MonsterDb.TaskMatch match = db.resolveTask("Kree'arra");
		assertTrue(db.countsAsKill(match, "Kree'arra"));
	}

	@Test
	public void findsOverride()
	{
		MonsterDb.TaskMatch match = db.resolveTask("Aberrant spectres");
		assertTrue(db.getOverride(match) != null);
	}
}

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

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

public class SlayerOverlay extends OverlayPanel
{
	private static final Color ACCENT = new Color(255, 235, 80);

	private final SlayerPlugin plugin;
	private final SlayerConfig config;

	@Inject
	SlayerOverlay(SlayerPlugin plugin, SlayerConfig config)
	{
		super(plugin);
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.TOP_RIGHT);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showTaskOverlay())
		{
			return null;
		}

		panelComponent.getChildren().clear();
		panelComponent.getChildren().add(TitleComponent.builder()
			.text("SLAYER")
			.color(ACCENT)
			.build());

		if (!plugin.hasTask())
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left("No task")
				.leftColor(Color.LIGHT_GRAY)
				.build());
			return super.render(graphics);
		}

		panelComponent.getChildren().add(LineComponent.builder()
			.left(plugin.getTaskName())
			.leftColor(Color.WHITE)
			.build());

		if (!plugin.getTaskLocation().isEmpty())
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left(plugin.getTaskLocation())
				.leftColor(Color.LIGHT_GRAY)
				.build());
		}

		if (plugin.getTaskTotal() >= 0)
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left("Kills")
				.right(plugin.getTaskDone() + " / " + plugin.getTaskTotal())
				.rightColor(ACCENT)
				.build());
			int remaining = plugin.getRemaining();
			panelComponent.getChildren().add(LineComponent.builder()
				.left("Remaining")
				.right(remaining < 0 ? "-" : Integer.toString(remaining))
				.rightColor(remaining == 0 ? Color.GREEN : ACCENT)
				.build());
		}
		else
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left("Kills")
				.right(Integer.toString(plugin.getTaskDone()))
				.rightColor(ACCENT)
				.build());
		}

		if (plugin.isTaskComplete())
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left("Task complete!")
				.leftColor(Color.GREEN)
				.build());
		}

		long xpGained = plugin.getSlayerXpGained();
		if (xpGained > 0)
		{
			panelComponent.getChildren().add(LineComponent.builder()
				.left("Session XP")
				.right(SlayerPlugin.formatAmount(xpGained))
				.rightColor(Color.WHITE)
				.build());
			long xpRate = plugin.getSlayerXpPerHour();
			if (xpRate > 0)
			{
				panelComponent.getChildren().add(LineComponent.builder()
					.left("XP/hr")
					.right(SlayerPlugin.formatAmount(xpRate))
					.rightColor(new Color(90, 200, 255))
					.build());
			}
		}

		return super.render(graphics);
	}
}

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

import java.io.BufferedInputStream;
import java.io.InputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;
import javax.sound.sampled.LineListener;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class HornSound
{
	private static final String LOGO = "/not-recognized-track1.wav";
	private static final String TASK_COMPLETE = "/haradrim-horn.wav";
	private static volatile Clip activeClip;

	private HornSound()
	{
	}

	public static void playLogo()
	{
		play(LOGO);
	}

	public static void playTaskComplete()
	{
		play(TASK_COMPLETE);
	}

	private static void play(String resource)
	{
		stop();
		Thread thread = new Thread(() -> playInternal(resource), "gienek-slayer-sound");
		thread.setDaemon(true);
		thread.start();
	}

	public static void stop()
	{
		Clip clip = activeClip;
		activeClip = null;
		if (clip != null)
		{
			try
			{
				clip.stop();
			}
			catch (IllegalStateException ignored)
			{
				// already closed by the line listener
			}
			clip.close();
		}
	}

	private static void playInternal(String resource)
	{
		try (InputStream in = HornSound.class.getResourceAsStream(resource))
		{
			if (in == null)
			{
				return;
			}
			Clip clip = AudioSystem.getClip();
			clip.open(AudioSystem.getAudioInputStream(new BufferedInputStream(in)));
			activeClip = clip;
			clip.addLineListener(new LineListener()
			{
				@Override
				public void update(LineEvent event)
				{
					if (event.getType() == LineEvent.Type.STOP)
					{
						clip.close();
						if (activeClip == clip)
						{
							activeClip = null;
						}
					}
				}
			});
			clip.start();
		}
		catch (Exception e)
		{
			log.warn("Failed to play sound {}", resource, e);
		}
	}
}

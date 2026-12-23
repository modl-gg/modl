package gg.modl.backend.transcription.audio;

import gg.modl.backend.ai.model.AiFailureKind;
import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusException;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

@Component
public class OpusToWav implements DisposableBean {
    static final int QUEUE = 4;
    static final Duration TIME_LIMIT = Duration.ofSeconds(60);
    private static final int MAX_FRAME_SAMPLES = WavWriter.SAMPLE_RATE * 120 / 1000;
    private static final int OPUS_TO_WAV_RATE = 48_000 / WavWriter.SAMPLE_RATE;

    private final ThreadPoolExecutor decoder = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(QUEUE), runnable -> Thread.ofPlatform().name("transcription-decode").daemon().unstarted(runnable),
        new ThreadPoolExecutor.AbortPolicy());

    public byte[] convert(byte[] oggOpus, long maxSeconds, long durationMs) throws AudioDecodeException {
        Future<byte[]> decoding;
        try {
            decoding = decoder.submit(() -> decode(oggOpus, maxSeconds, durationMs));
        } catch (RejectedExecutionException busy) {
            throw new AudioDecodeException(AiFailureKind.BUSY);
        }
        try {
            return decoding.get(TIME_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException slow) {
            decoding.cancel(true);
            throw new AudioDecodeException(AiFailureKind.TIMEOUT);
        } catch (InterruptedException interrupted) {
            decoding.cancel(true);
            Thread.currentThread().interrupt();
            throw new AudioDecodeException(AiFailureKind.TIMEOUT);
        } catch (ExecutionException failed) {
            throw new AudioDecodeException(AiFailureKind.INVALID_REQUEST);
        }
    }

    static byte[] decode(byte[] oggOpus, long maxSeconds, long durationMs)
        throws AudioFormatException, OpusException, InterruptedException {
        OggOpusStream stream = OggOpusReader.read(oggOpus);
        OpusDecoder opus = new OpusDecoder(WavWriter.SAMPLE_RATE, stream.channels());
        long maxSamples = WavWriter.SAMPLE_RATE * maxSeconds;
        short[] frame = new short[MAX_FRAME_SAMPLES * stream.channels()];
        long expected = Math.ceilDiv(Math.max(0, durationMs) * WavWriter.SAMPLE_RATE, 1000L) + MAX_FRAME_SAMPLES;
        short[] mono = new short[(int) Math.max(1, Math.min(maxSamples, expected))];
        int count = 0;
        int skip = stream.preSkip() / OPUS_TO_WAV_RATE;
        for (byte[] packet : stream.packets()) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            int decoded = opus.decode(packet, 0, packet.length, frame, 0, MAX_FRAME_SAMPLES, false);
            for (int sample = 0; sample < decoded; sample++) {
                if (skip > 0) {
                    skip--;
                    continue;
                }
                if (count >= maxSamples) {
                    throw new AudioFormatException("audio longer than the provider accepts");
                }
                if (count == mono.length) {
                    mono = Arrays.copyOf(mono, (int) Math.min(maxSamples, Math.max(1L, (long) mono.length * 2)));
                }
                mono[count++] = mix(frame, sample, stream.channels());
            }
        }
        return WavWriter.mono16(mono, count);
    }

    private static short mix(short[] frame, int sample, int channels) {
        if (channels == 1) {
            return frame[sample];
        }
        return (short) ((frame[sample * 2] + frame[sample * 2 + 1]) / 2);
    }

    @Override
    public void destroy() {
        decoder.shutdownNow();
    }
}

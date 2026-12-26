# Client encoder samples

The phrases and the noise of `fixtures/voice/`, and a music sample, encoded the way the voice chat clients encode a microphone. They are for calibrating the open microphone meter (`MicActivityMeter`) before it may ever do more than count.

`npm run fixture:voice -- --calibration` renders them in a pinned container and writes the `.packets` files and `SHA256SUMS` here. The committed files match `SHA256SUMS`. No test feeds them to the meter, because it counts only the timing and size of packets.

| Setting | Value | Simple Voice Chat | Plasmo Voice |
|---|---|---|---|
| Sample rate, channels | 48 kHz, mono | same | same |
| Frame | 20 ms | same | same |
| Application | VOIP | same | same |
| Bitrate | 51,000 bit/s, variable | libopus automatic bitrate | libopus automatic bitrate |
| Complexity | 9 | libopus default | libopus default |

libopus derives the automatic bitrate from the frame length and the sample rate: `60 * 50 + 48000` for mono. Both mods use the same default settings, so one set of samples stands for both. They are not recordings of the mods themselves: noise suppression, automatic gain, and voice activation of a client are not in them.

A `.packets` file is a sequence of Opus packets, each after its length as an unsigned 16-bit big-endian number.

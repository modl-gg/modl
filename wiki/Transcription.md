# Transcription

modl can turn voice clips into text with a speech-to-text provider. The owner connects it in Panel > Settings > Moderation > Transcription, or in `embedded.transcription` (plugin) or `MODL_TRANSCRIPTION_*` (separate panel). No provider or model is preselected. modl never stores the audio it sends; the provider's retention applies.

## Connect a provider

| Provider id | Provider | Key | Timestamps | Speech probability | Trains on audio by default |
|---|---|---|---|---|---|
| `openai` | OpenAI | required | yes | yes | no |
| `groq` | Groq | required | yes | yes | no |
| `mistral` | Mistral | required | yes | no | yes |
| `deepgram` | Deepgram | required | yes | no | no (modl opts out of model improvement) |
| `gemini` | Google Gemini | required | model estimate | no | yes on the free tier |
| `speaches` | Speaches, default `http://localhost:8000/v1` | optional | yes | yes | no |
| `ollama` | Ollama, default `http://localhost:11434/v1` | optional | no | no | no |
| `whisper-cpp` | whisper.cpp server, default `http://localhost:8080/v1` | optional | yes | no | no |
| `vllm` | vLLM, default `http://localhost:8000/v1` | optional | no | no | no |
| `localai` | LocalAI, default `http://localhost:8080/v1` | optional | no | no | no |
| `custom` | any OpenAI-compatible `/audio/transcriptions` server; set the base URL | optional | no | no | no |

```yaml
embedded:
  transcription:
    provider: "groq"
    api-key: "<provider key>"
    model: "<model id>"
    base-url: ""
```

- A provider, key, base URL, or model set in `connection.yml` or the environment fixes that field. A key also fixes the provider and base URL, and a key saved in the panel is used only with the base URL it was saved for.
- The base URL ends before `/audio/transcriptions`. Plain `http` works only for local and private addresses. Changing the base URL drops the saved key.
- A provider that trains on audio by default needs the owner to confirm the warning before it is used (see [Privacy](#privacy)).
- Test (5 per minute) sends a short bundled clip and shows the text the provider returned. A model that returns only text gives no timestamps and no speech probability, whatever its provider supports; once a Test shows that, automatic actions from voice cannot be turned on for it.
- Ollama and whisper.cpp receive 16 kHz WAV, converted by modl; the others receive the Ogg Opus clip as recorded.
- Ollama and Gemini run audio-capable language models rather than speech-to-text models.

## Local servers

whisper.cpp and LocalAI listen on 8080 by default, the same port as the built-in panel. Start them on another port and set the base URL to match.

Speaches (Docker):

```yaml
services:
  speaches:
    image: ghcr.io/speaches-ai/speaches:latest-cpu
    ports:
      - "8000:8000"
```

Ollama: pull an audio-capable model, such as `ollama pull gemma4:e2b`, and choose it as the model.

whisper.cpp: `whisper-server -m models/ggml-base.en.bin --port 8090 --inference-path /v1/audio/transcriptions`, then use `http://localhost:8090/v1`.

From Docker, reach a server on the host at `host.docker.internal`.

## Privacy

Each clip modl transcribes is sent to the connected provider, together with the vocabulary list. A provider on your own network also gets the names of the speakers and of the server, which help it spell them; no other provider does. modl never stores the audio it sends; what the provider keeps, and whether it trains on the audio, follows the provider's own terms. A local server keeps the audio on your own machines.

| Provider | Data terms |
|---|---|
| OpenAI | [Your data](https://platform.openai.com/docs/guides/your-data) |
| Groq | [Your data](https://console.groq.com/docs/your-data) |
| Mistral | [Terms and privacy policy](https://mistral.ai/terms) |
| Deepgram | [Privacy policy](https://deepgram.com/privacy), [Model Improvement Partnership](https://developers.deepgram.com/docs/the-deepgram-model-improvement-partnership-program) |
| Google Gemini | [Gemini API terms](https://ai.google.dev/gemini-api/terms) (free and paid tiers differ) |

- A provider that trains on audio by default (Mistral, and Gemini on the free tier) is used only after the owner confirms the warning for that provider. The confirmation is kept per provider; another provider asks again.
- While the address is not known to be local or private, the page warns that voice clips are sent to that provider.

## Languages and vocabulary

- Languages: up to 4 codes such as `en` or `de`. With one code, providers that take a language get it; otherwise the language is detected. Mistral always detects the language itself.
- Vocabulary: up to 100 names and terms (32 characters each), one per line. modl adds them to the provider's prompt or keyword list where the provider supports one: OpenAI, Groq, Deepgram (Nova-3 and Flux models), Speaches, whisper.cpp, vLLM, and LocalAI. Mistral, Gemini, Ollama, and Custom ignore the list.

## Reports

| What | Rule |
|---|---|
| When | set by Transcribe report voice clips in [AI Moderation](AI-Moderation#voice-reports): when staff open the report, or when it arrives |
| Per reporter | at most the automatic transcriptions per reporter per hour (default 5) in both modes; clips past it wait for a later open or report change |
| Order | the reported player's track first; other speakers only within 5 seconds of the reported player's speech, and only when that track produced text |
| What is sent | only the speech of a track, joined with short silences; timestamps are mapped back onto the clip |
| Dropped lines | no-speech probability 0.6 or higher, known filler such as "thanks for watching", text stamped after the end of the audio that was sent, mostly vocabulary terms, or a language outside the list with low confidence |
| Faint lines | low confidence, a provider without speech probability, or a language model |
| Retries | up to 3 attempts; while the provider cannot be reached, is overloaded, or limits requests, the clip waits for up to 24 hours without using an attempt; while the key, the quota, or the model is refused, it waits until the owner fixes that; a restart resumes queued and running jobs |
| Turned off | with Transcribe report voice clips set to Off, waiting automatic transcriptions are skipped and nothing more is sent for them; after it is turned on again, a skipped clip is queued at the next open or report change. Staff can still use Transcribe |
| Manual | Transcribe on a voice clip (player view rule, `voice.listen`, and `ticket.reply.all`): the reported player's track by default, or all tracks |
| Retention | transcripts and transcription jobs are kept with their clip and deleted with it |

The voice clip window lists the transcript as one timeline (time, speaker, text); clicking a line plays from there. A shared clip shows the reported player's transcript. Voice data exports include each track's transcript.

When no provider is ready, the budget is used up, or the provider keeps failing or refuses the connection, transcription pauses with one console line, and reports wait with their audio until it resumes.

## Limits and billing

The limits and the price are under Advanced on the Transcription page. Usage is counted in submitted audio minutes, rounded up to the provider's minimum per request. The charge is taken before the request and returned when it fails; the counters survive a restart and start again on the full hour and at 00:00 UTC. The limits per reporter and per staff member count the last 60 minutes. Report and [live](Live-Moderation#live-voice) transcription have separate limits, set on the same page.

| Limit (default) | Range |
|---|---|
| 60 report audio minutes per hour | 1 to 6,000 |
| 600 report audio minutes per day | 1 to 100,000 |
| 1 report transcription at a time | 1 to 8 |
| 10 audio minutes sent per clip, re-runs included | 1 to 60 |
| 5 automatic transcriptions per reporter per hour | 1 to 1,000 |
| 10 manual transcriptions per staff member per hour | 1 to 1,000 |
| 30 live audio minutes per hour | 1 to 6,000 |
| 300 live audio minutes per day | 1 to 100,000 |
| 1 live transcription at a time | 1 to 8 |

The price per audio minute is optional; modl uses it only to estimate cost. A rate limit from the provider lowers how many requests run at once until requests succeed again; repeated failures, including rate limits while only one request runs, pause transcription for a while.

## Accuracy

Speech-to-text models can invent text on silence or noise. Treat a transcript as a lead to the clip, not as evidence on its own.

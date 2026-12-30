# AI Moderation

An AI model can review reports and suggest or apply a punishment. Only the report's evidence is sent to the provider, with players named by handles instead of usernames: the reported chat of chat reports (`/chatreport`) and, with [voice reports](#voice-reports) on, the transcripts of the report's voice clips. [Live Moderation](Live-Moderation) escalation also sends recent chat around a flagged line and the text of flagged speech. Each ticket is analysed once, and once more when late transcripts arrive while the verdict is still undecided; a closed ticket is never analysed.

## Connect a provider

The owner sets this in Panel > Settings > Tickets > AI moderation > Provider, or in `embedded.ai` (plugin) or `MODL_AI_*` (separate panel). No model is preselected.

| Provider id | Provider | Key |
|---|---|---|
| `openai` | OpenAI | required |
| `anthropic` | Anthropic | required |
| `gemini` | Google Gemini | required (`MODL_GEMINI_API_KEY` also works) |
| `deepseek` | DeepSeek | required |
| `qwen` | Qwen (Alibaba Model Studio), regions Singapore, China, US | required |
| `moonshot` | Moonshot AI (Kimi) | required |
| `zhipu` | Zhipu GLM | required |
| `minimax` | MiniMax | required |
| `openrouter` | OpenRouter | required |
| `ollama` | Ollama, default `http://localhost:11434/v1` | optional |
| `lm-studio` | LM Studio, default `http://localhost:1234/v1` | optional |
| `custom` | any OpenAI-compatible server; set the base URL | optional |

```yaml
embedded:
  ai:
    provider: "openai"
    api-key: "<provider key>"
    model: "<model id>"
    base-url: ""
```

- A provider, key, base URL, or model set in `connection.yml` or the environment fixes that field. A key also fixes the provider and base URL, and a key saved in the panel is used only with the base URL it was saved for.
- For OpenAI-compatible providers the base URL ends before `/chat/completions`. Plain `http` works only for local and private addresses.
- From Docker, reach a model on the host at `host.docker.internal`; the compose file maps it, also on Linux.
- Give local models a large context (Ollama: `OLLAMA_CONTEXT_LENGTH=16000`); reported chat can be up to 32,000 characters. Test small models on a few reports before turning on automatic actions.

## Behavior

In the Reports tab of the same page, staff with `admin.settings.modify` turn on AI review (suggestions shown on the ticket) and automated actions (suggestions applied on their own), and pick which punishment types the AI may suggest, each with a description for the model. A type can be turned on only while it has a length for every severity and offense level and is neither manual nor tied to a username or skin change; a type that stops qualifying later stays in the list but is not offered to the model, and deleting a punishment type removes it from the list. While no selected type qualifies, reports are not analysed, and Punishment types AI can suggest in Settings > System > Status warns. Changes on this page are recorded in the audit log. Staff with `ticket.close.all` and the suggested type's `punishment.apply.<ordinal>` apply a suggestion from the ticket, which closes and locks the report; staff with `ticket.reply.all` dismiss it.

The owner changes these limits under Provider > Advanced.

| Limit (default) | Range |
|---|---|
| 60 calls per hour | 1 to 10,000 |
| 500 calls per day | 1 to 100,000 |
| 5 reports per reporter per hour | 1 to 1,000 |
| 2 calls at once | 1 to 16 |
| 4096 output tokens | 256 to 32,768 |

Every request counts as a call, retries included. The calls start again on the full hour and at 00:00 UTC; the limit per reporter counts the last 60 minutes. The output token limit also applies to the live model of [Live Moderation](Live-Moderation).

One report has 2 minutes. An invalid or refused answer stores nothing. A report skipped because of a call limit, a pause, or a provider failure is tried again between 10 and 70 minutes after it was made; one past its reporter's limit is not. Changing the provider or model keeps automatic actions on.

## Verdicts and automated punishments

| Verdict | Result |
|---|---|
| No violation | stored without a suggestion |
| Violation quoting the reported player's chat, confidence 0.85 or higher, automated actions on | applied: the punishment is issued and the report closed and locked |
| Violation below 0.85, or automated actions off | suggestion on the ticket |
| Violation of a player who was punished after the quoted message, or is already serving a punishment of the same kind | suggestion on the ticket, which stays open |
| Violation without a quote of the reported player's own chat | marked Unverified on the ticket, never applied |

The ticket shows each quoted chat line under the verdict, as it appears in the chat log. A quote matches a line when it is the whole line or at least 3 characters of whole words from it; a quote that does not match is dropped and the verdict stays.

An automated punishment is enforced at once but adds no offender points until a staff member confirms it:

| Action | Where | Permission | Result |
|---|---|---|---|
| Confirm | the ticket, or the punishment in the player's history | `punishment.modify` | the punishment counts its points; the record shows Automated punishment confirmed |
| Dismiss | the ticket | `ticket.reply.all` and `punishment.modify.pardon` | the punishment is pardoned |

Confirm stays available after the punishment expires, so its points can still count. Pardoning or rolling back an automated punishment ends it without points. Applying a suggestion by hand counts as staff confirmation.

Automated punishments issued before 3.0.0 also count no points until they are confirmed: confirm them from the player's history, where Show all lists punishments older than 30 days.

## Voice reports

The owner sets these under Voice reports on the same page. They need a [transcription provider](Transcription) and [voice evidence](Voice-Chat).

| Setting (default) | Choices |
|---|---|
| Transcribe report voice clips (Off) | Off; When staff open the report (the first staff member who may view players and has `voice.listen` starts the transcription by opening it); When the report arrives |
| Analyze voice transcripts (off) | on or off; needs AI review and a connected AI provider |
| Allow automated actions from voice (off) | on or off; offered only with a provider that reports segment timestamps and speech probability and is not a language model |

Turning transcription on needs the owner to confirm the warning that report voice clips are sent to the transcription provider.

| Report | When it is analysed |
|---|---|
| Chat report without voice | at once, as before |
| Voice only | once the voice clips are transcribed |
| Chat and voice | once the voice clips are transcribed, or 10 minutes after the report with what is ready by then; analysed once more when later transcripts arrive while the verdict is undecided |

Voice quotes appear under the verdict with the speaker and the time; clicking one opens the clip at that line. A quote whose clip was deleted shows as removed. A voice verdict is applied on its own only when every condition holds; otherwise it stays a suggestion:

- automated actions and Allow automated actions from voice are on, and the confidence is 0.85 or higher
- the clip was uploaded with a full-trust server key (a proxy or standalone server)
- the provider reports segment timestamps and speech probability and is not a language model
- at least one quote is the reported player's own speech, with a no-speech probability below 0.5, and is not mostly vocabulary terms

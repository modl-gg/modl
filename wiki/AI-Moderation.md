# AI Moderation

An AI model can review chat reports (`/chatreport`) and suggest or apply a punishment. Only reported chat is sent to the provider, with players named by handles instead of usernames, unless [Live Moderation](Live-Moderation) escalation is on, which also sends recent chat around a flagged line. Each ticket is analysed once, never when closed.

## Connect a provider

The owner sets this in Panel > Settings > Tickets > AI moderation, or in `embedded.ai` (plugin) or `MODL_AI_*` (separate panel). No model is preselected.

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

On the same page, staff with `admin.settings.modify` turn on AI review (suggestions shown on the ticket) and automated actions (suggestions applied on their own), and pick which punishment types the AI may suggest, each with a description for the model. A type can be turned on only while it has a length for every severity and offense level and is neither manual nor tied to a username or skin change; a type that stops qualifying later stays in the list but is not offered to the model, and deleting a punishment type removes it from the list. Changes on this page are recorded in the audit log. Staff with `ticket.close.all` and the suggested type's `punishment.apply.<ordinal>` apply a suggestion from the ticket, which closes and locks the report; staff with `ticket.reply.all` dismiss it.

The owner changes these limits under AI provider > Usage limits.

| Limit (default) | Range |
|---|---|
| 60 calls per hour | 1 to 10,000 |
| 500 calls per day | 1 to 100,000 |
| 5 reports per reporter per hour | 1 to 1,000 |
| 2 calls at once | 1 to 16 |
| 4096 output tokens | 256 to 32,768 |

An invalid or refused answer stores nothing. Changing the provider or model keeps automatic actions on.

## Verdicts and automated punishments

| Verdict | Result |
|---|---|
| No violation | stored without a suggestion |
| Violation quoting the reported player's chat, confidence 0.85 or higher, automated actions on | applied: the punishment is issued and the report closed and locked |
| Violation below 0.85, or automated actions off | suggestion on the ticket |
| Violation without a quote of the reported player's own chat | marked Unverified on the ticket, never applied |

The ticket shows each quoted chat line under the verdict, as it appears in the chat log. A quote matches a line when it is the whole line or at least 3 characters of whole words from it; a quote that does not match is dropped and the verdict stays.

An automated punishment is enforced at once but adds no offender points until a staff member confirms it:

| Action | Where | Permission | Result |
|---|---|---|---|
| Confirm | the ticket, or the punishment in the player's history | `punishment.modify` | the punishment counts its points; the record shows Automated punishment confirmed |
| Dismiss | the ticket | `ticket.reply.all` and `punishment.modify.pardon` | the punishment is pardoned |

Confirm stays available after the punishment expires, so its points can still count. Pardoning or rolling back an automated punishment ends it without points. Applying a suggestion by hand counts as staff confirmation.

Automated punishments issued before 3.0.0 also count no points until they are confirmed: confirm them from the player's history.

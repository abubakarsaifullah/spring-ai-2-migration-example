# Spring AI 2.0 Migration Guide: Upgrading from 1.1 to 2.0 and 2.1 on Spring Boot 4

The end state of a Spring AI 1.1 to 2.1 upgrade: a Spring Boot 4.2 order-support API with a ChatClient tool loop run by ToolCallingAdvisor, provider-native plus schema-validated structured output, conversation memory keyed by an explicit conversation id, and an OpenAI or Ollama provider switch, all covered by offline deterministic tests.

Companion article: [Spring AI 2.0 Migration Guide: Upgrading from 1.1 to 2.0 and 2.1 on Spring Boot 4](https://www.abubakarsaifullah.com/blog/spring-ai-2-migration-guide)

## Architecture and flow

1. REST requests are validated (customer header, conversation id, body) before any model call.
2. The conversation ChatClient carries the system prompt and a MessageChatMemoryAdvisor; every call passes MemoryAdvisor.CONVERSATION_ID namespaced by customer.
3. The lookup_order @Tool is attached per request; the customer id reaches it through ToolContext, never through the prompt.
4. ChatClient auto-registers ToolCallingAdvisor, which runs the tool loop within the configured spring.ai.tools.limits.
5. A separate stateless ChatClient returns an IssueAssessment record using useProviderStructuredOutput() and validateSchema(), followed by Jakarta Bean Validation.

## Prerequisites

- JDK 21
- Maven 3.9 or newer
- Either an OpenAI API key, or Ollama installed locally (tests need neither)
- A chat model that supports tool calling

## Technology baseline

| Component | Version or choice |
| --- | --- |
| Java | 21 |
| Spring Boot | 4.2.0 |
| Spring AI | 2.1.0 |
| Build | Maven |

## Environment variables

Copy the example file and export the values in your shell. Spring Boot does not automatically load a repository-root `.env` file.

```bash
cp .env.example .env
set -a
. ./.env
set +a
```

| Variable | Local default | Purpose |
| --- | --- | --- |
| `OPENAI_API_KEY` | Required; no default | OpenAI secret; required only on the default profile |
| `OPENAI_CHAT_MODEL` | `gpt-4.1-mini` | Tool-capable OpenAI chat model; pinned because the Spring AI default changed between 1.1 and 2.x |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama endpoint used by the ollama profile |
| `OLLAMA_CHAT_MODEL` | `llama3.1` | Local tool-capable chat model |

Never commit a populated `.env` file or real credentials.

## Choosing a model provider

This project ships both providers. Nothing is commented out and no file needs editing to switch.

| Provider | How it runs | Command |
| --- | --- | --- |
| OpenAI (default) | Hosted API, needs `OPENAI_API_KEY` | `mvn spring-boot:run` |
| Ollama | Local models, no API key, no outbound calls | `mvn spring-boot:run -Dspring-boot.run.profiles=ollama` |

### Run on OpenAI

```bash
export OPENAI_API_KEY=sk-your-key
mvn spring-boot:run
```

### Run on Ollama

Install [Ollama](https://ollama.com), start it, and pull the models once:

```bash
ollama pull llama3.1
ollama list
```

Then start the application on the `ollama` profile:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=ollama
```

The same switch works for a packaged jar and for containers:

```bash
java -jar target/*.jar --spring.profiles.active=ollama
SPRING_PROFILES_ACTIVE=ollama java -jar target/*.jar
```

### How the switch works

`spring.ai.model.chat` select the active model auto-configuration. The default document sets it to `openai`; the `ollama` profile overrides it to `ollama`. Because only one provider is active at a time, an unused provider never opens a connection or requires credentials.

Override the model names without touching configuration files:

```bash
OLLAMA_CHAT_MODEL=qwen2.5 mvn spring-boot:run -Dspring-boot.run.profiles=ollama
```

- The conversation endpoint depends on tool calling. llama3.1 supports it; a model without tool support answers in prose and never calls lookup_order.
- Provider-native structured output on Ollama is model-specific; validateSchema() re-asks with the validation error when a local model returns non-conforming JSON.


## Build, test, and run

```bash
mvn clean verify
mvn spring-boot:run
```

## Usage example

```bash
curl --fail-with-body -X POST http://localhost:8080/api/conversations/conv-0001/messages \
  -H 'Content-Type: application/json' -H 'X-Customer-Id: CUST-42' \
  -d '{"message":"Where is my order ORD-1001?"}'

curl --fail-with-body http://localhost:8080/api/conversations/conv-0001/messages -H 'X-Customer-Id: CUST-42'

curl --fail-with-body -X POST http://localhost:8080/api/assessments \
  -H 'Content-Type: application/json' \
  -d '{"message":"My parcel is a week late and nobody answers my emails"}'

curl --fail-with-body -X DELETE http://localhost:8080/api/conversations/conv-0001 -H 'X-Customer-Id: CUST-42'
```

## Testing

Run the complete Maven verification lifecycle:

```bash
mvn clean verify
```

The included tests focus on the deterministic boundaries described in the article. Provider-backed behaviour still requires valid model access and environment-specific integration testing.

## Troubleshooting

- "required a single bean, but 2 were found" for ChatModel means spring.ai.model.chat is not set while both model starters are on the classpath.
- "conversationId cannot be null" means a call reached the memory advisor without MemoryAdvisor.CONVERSATION_ID.
- ToolCallLimitExceededException (returned as 502) means the model exceeded spring.ai.tools.limits; check the tool description before raising the limits.
- A local model that never calls lookup_order usually lacks tool-calling support.

## Security and production notes

- Derive the customer id from the authenticated principal instead of the X-Customer-Id header.
- Replace the in-memory ChatMemoryRepository with a durable store, and plan the move from the deprecated ChatMemory API to the Spring AI 2.1 Session API.
- Keep spring.ai.tools.resolution.fallback.enabled=false and attach tools per request.
- Leave prompt and completion logging off, add rate limits, provider timeouts and an evaluation suite against the real model.

## Source synchronization

The Java, XML, YAML, SQL, JSON, and text source files in this folder are synchronized from the matching article code fences. The portfolio command `npm run sync:projects` regenerates them, and `npm run validate:projects` checks that article and repository source still match. Files such as this README, `.env.example`, and local Compose helpers are repository support files and are not presented as article snippets.

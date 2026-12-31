# AI providers

Open **AI providers** from setup or **Details**. Chat with Ollama, OpenAI, or Gemini without linking a Muse account. The original Muse voice and pairing flow is still available.

Choose a provider, enter a model ID, then send a prompt. OpenAI and Gemini each require their own API key. Mimo sends the key to the selected provider's official HTTPS endpoint and holds it in the screen's memory. The screen clears the key when you switch providers or close it. Choose a model with function calling if you want phone control.

## Ollama on a Windows PC

Start Ollama and download a local model on the PC. With the phone connected by USB and ADB authorized, run:

```powershell
ollama list
adb -d reverse tcp:11434 tcp:11434
```

In Mimo choose **Ollama**, enter `http://127.0.0.1:11434`, then enter the model ID shown by `ollama list`. This route keeps Ollama bound to the PC's loopback interface. You can also enter a trusted HTTPS URL that resolves to a private address, for example an HTTPS proxy for Ollama on your LAN. Mimo connects to an Ollama server. It does not bundle model weights or automatically download them.

## Device actions and privacy

Chat is text-only by default. For a single request, **Allow phone tools for this request** permits the selected provider to receive visible accessibility text. It also requires Mimo's accessibility and notification setup. Mimo returns to the previous app when it starts such a request. You can use the request notification to return to Mimo and stop or view the result.

Every phone action passes through the same policy and approval checks as the Muse integration. These providers have no screenshot tool. Mimo does not switch providers if a request fails. Each send is a separate request, with tool results included only within that request. Cloud API use may count against the selected account's quota.

## Verification

The Windows Java 21 build passed 262 host tests, including adapter tests for both cloud destinations and the bounded device-tool loop. On the Galaxy S24 FE, Mimo sent a synthetic text prompt over USB to an Ollama-compatible loopback fixture and displayed its response. The fixture test used no API key or cloud call. A live Ollama model and live cloud accounts were outside this run.

In the Windows setup follow-up, Ollama served the downloaded `qwen3:4b` model at the local endpoint. The model download was 2.5 GB. Ollama reported 3.2 GB loaded, CPU inference and a 4,096-token context. A live Chat Completions request returned `phone_open({"name":"Calculator"})`. In a separately authorized phone test, MIMO reached the local Ollama server over USB. Ollama recorded HTTP 500 and stopped the runner request before Calculator was observed in the foreground. The reason for the request ending and a successful physical tool run remain open.

References: [Ollama API compatibility](https://docs.ollama.com/api/openai-compatibility), [OpenAI Chat Completions](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create), and [Gemini API compatibility](https://ai.google.dev/gemini-api/docs/openai).

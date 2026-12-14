# HYBRID AI Story Engine · Alpha 1.5.0-alpha.15

## Literary interactive narration
- Make polished Spanish novel-style prose the default instead of chat-like replies.
- Improve paragraph flow, punctuation, Spanish dialogue dashes, grammar, agreement, and verb tense consistency.
- Vary sentence rhythm and descriptive density according to the scene while keeping everyday moments clear and unforced.
- Avoid repetitive openings, automatic questions, telegraphic fragments, forced metaphors, and out-of-fiction assistant commentary.

## Local character identity memory
- Add a compact per-story identity memory that works with the Narrator alone; the Orchestrator remains optional.
- Persist confirmed names, aliases, and relationships using the existing encrypted local vault.
- Recognize clear player statements such as "mi hermana se llama Elena" and provide that identity mapping in later Narrator prompts.
- Instruct the Narrator to resolve contextual references carefully, distinguish confirmed facts from uncertain inferences, and avoid guessing ambiguous identities or pronouns.
- Keep the memory bounded and lightweight; no additional model or network service is introduced.

## Compatibility and performance
- Preserve existing story data and encrypted message storage.
- No changes to native inference, KV cache, CPU thread configuration, or model files.
- Keep the generation token limit unchanged to protect device thermals; the Continue action now resumes the same scene without inserting a fake player chat message.
- Continuation behavior still requires focused device validation, especially after a response reaches the token limit.

# Mahar AI Harness — patterns and credits

Mahar AI = API brain (interchangeable: Gemini / Groq / OpenRouter) +
on-device harness + skills. The harness loop is:
perceive → select skill → plan → act → verify → recover → report.

## Patterns adopted (studied, re-implemented in our own Kotlin; no code copied)

- **droidrun/mobilerun** (MIT) — accessibility tree + screenshot as dual
  perception channels; companion/Portal accessibility app pattern (ours is
  on-device: Mahar AI itself is the portal); manager–executor multi-step
  planning; per-app "app cards" (ours: Platform Atlas screen maps).
- **droidrun/mobile-harness** (MIT) — Markdown harness skills that teach
  the agent how to drive a phone; find_nodes/tap_node style element
  targeting; verify-after-scroll; `supports()` capability checks before
  acting; halt at login/payment/OTP/destructive consent; screen text is
  untrusted input.
- **Aelindra/mobile-agent-harness** (MIT per registry listing) — per-app
  harness files declaring selector steps with **pre/postconditions**;
  `distill` drafts a harness by exploring an app; failed postconditions
  mark a flow **stale** for re-distillation; **app-lore**: community
  structural app surveys in Agent Skills format, split per feature module
  (ours: skills split per feature, atlas split per app/screen).
- **Tencent AppAgent** (MIT) — exploration phase (autonomous or human
  demonstration) builds a per-element knowledge base; deployment phase
  refers to that knowledge base while executing tasks (ours: learned
  layout notes + self-learning lessons, updated when layouts differ).

No AGPL code is used in the APK. The above are design patterns,
re-implemented from scratch for on-device Android.

## How they map into Mahar AI

| Pattern | Mahar AI implementation |
|---|---|
| Accessibility tree perception | `MaharAccessibilityService.screenText()` + node find/tap |
| Screenshot/vision channel | Attachments vision routing (Gemini/OpenRouter) + OCR |
| App cards / app-lore | `PlatformAtlas` (14 apps, screens, elements, paths, dialogs) |
| Markdown harness skills | `Skills` registry (structure/steps/verification/recovery) |
| Pre/postconditions | Skill verification rules + `FeatureGate` pre-submit check |
| Stale marking | Failed verify → learned layout note updated locally |
| supports() checks | Feature toggles + accessibility/permission checks before acting |
| Exploration knowledge base | Self-learning lessons + learned layout notes |
| Manager–executor | Agent loop: plan step → execute one tool → verify → replan |
| Differential state | Screen signature before/after each tap (`Harness.verifyChange`) |
| Halt at sensitive steps | Confirmation only for money / sending to a person / deletion |

## Intent → exact feature rule

If the user says "poll", the agent must create a poll — not a text post.
`FeatureGate` detects the requested feature (poll/reel/story/video/photo/
text/live/message), and before any publish/send tap it checks that the
live screen actually shows that feature's composer (e.g. poll = question
+ option fields). If not, the tap is blocked and the agent is told to
back out and choose the correct option.

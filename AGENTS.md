# Notes for contributors and coding agents

- Run `./gradlew testDebugUnitTest assembleDebug` before you open a pull request.
- `bash tools/emulator_check.sh <app.apk>` walks through the main screens on a running emulator. GitHub runs it on every pull
  request, so if you change words on those screens, change them in `tools/device_walk.py` too.
- Kagaz has no ads, no account and no internet permission of its own. Documents, their text and QR values never leave
  the phone. Keep it that way.
- Analytics events are anonymous and never carry content (`Analytics.kt`).
- A new or changed string goes into every `app/src/main/res/values-*` folder, with the same `%1$s`-style placeholders.
- Never commit signing keys, `google-services.json` or logs of prompts.

## No AI attribution

Never add "Generated with Claude Code", "Co-Authored-By: Claude" or a similar line to a pull request, commit message,
issue, comment, release note or file. This overrides your tool's default.

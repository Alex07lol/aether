# Aether Microsoft Authentication Architecture

## Configured Application ID
- **Primary Client ID**: `b1355fa3-d79e-4560-a3ec-aec0b7e862be` in `MicrosoftLogin.java` (`CLIENT_ID`).
- **Override Hooks**: `AETHER_MICROSOFT_CLIENT_ID` environment variable or `<gameDir>/config/aether-microsoft-client-id.txt`.
- **Flow**: Public-client OAuth 2.0 (`https://login.microsoftonline.com/consumers/oauth2/v2.0/`) with PKCE (`S256`), `state` validation, and `127.0.0.1` loopback redirect URI (plus device-code fallback), followed by Xbox Live -> XSTS -> Minecraft Services -> entitlement verification -> profile fetch.

## Security & Credential Storage
- **Windows**: `AccountVault` stores refresh tokens in Windows Credential Manager (`Advapi32.CredWriteW` / `CredReadW` / `CredDeleteW`, target `AetherClient/<clientId>/<uuid>`). Only UUID-named profile label files (`<= 16` ASCII username chars) exist under `config/aether-microsoft/`.
- **Linux**: `AccountVault` uses Freedesktop Secret Service (`secret-tool`) and refuses plaintext refresh-token storage if unavailable.
- **Token Hygiene**: No client secret is embedded. Refresh tokens and Minecraft access tokens are never written to logs, crash reports, replay containers, or presence packets. Tauri launcher passes the Minecraft access token over private stdin pipe to the game process (`LoginSessionMixin`).

## Verification Matrix
- Automated unit tests (`AuthSecurityTest`): PKCE/UUID validation, offline vs authenticated session distinction, active-multiplayer account-switch guard, invalid/expired token error handling, and `GameProcess.command` token enforcement.
- Live Microsoft sign-in & Hypixel/Minemen authenticated join: requires interactive developer-controlled browser sign-in (cannot be automated in headless CI without credentials).

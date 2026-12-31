# Aether Windows client updates

The production Fabric launcher lives in [aether-launcher/fabric](https://github.com/Alex07lol/aether-launcher/tree/main/fabric). The older in-tree launcher is retained for reference. To build locally, check out both repositories side by side or set AETHER_LAUNCHER_DIR to the absolute path of the fabric folder.

## First release

1. Generate an Ed25519 key on a trusted computer outside either checkout. Keep a secure backup. The following commands use OpenSSL 3 and GitHub CLI in Bash. They provision a new deployment only. Keep the same key across future builds.

   ```bash
   umask 077
   mkdir aether-release-keys && cd aether-release-keys
   openssl genpkey -algorithm ED25519 -out signing.pem
   openssl pkey -in signing.pem -pubout -outform DER -out public.der
   public=$(python -c 'print(open("public.der","rb").read()[-32:].hex())')
   gh secret set AETHER_UPDATE_SIGNING_KEY -R Alex07lol/aether < signing.pem
   gh variable set AETHER_UPDATE_PUBLIC_KEY -R Alex07lol/aether-launcher --body "$public"
   ```

2. Restrict writes to release branches, tags and workflows to trusted publishers. Run the client feed workflow on main. Check that client-stable contains AetherClient-win64.json and its build tag contains AetherClient-win64.zip.
3. Build the Fabric launcher from its own repository and distribute the new executable once. Existing ZIP-only launchers don't read this feed. Test first in a clean AETHER_GAME_DIR, then against a copy of an existing install.

## Subsequent builds

Main and v* tags publish stable. The beta and nightly branches publish their respective feeds on push. Each successful build publishes a complete archive under a unique release tag, then switches the channel index. Keep referenced releases available. The launcher downloads individual changed files using HTTP byte ranges. A changed JAR transfers as one file. The first install and servers returning HTTP 200 to a range request use the full verified ZIP.

A rollback requires a fresh build of the reverted source with a higher sequence. Never replace a published archive in place. Loss of the signing key requires a new launcher trust anchor and a migration for installed receipts.

Run publisher tests with Python 3.12 and OpenSSL 3.

```bash
python -m unittest discover -s scripts -p test_update_feed.py
```

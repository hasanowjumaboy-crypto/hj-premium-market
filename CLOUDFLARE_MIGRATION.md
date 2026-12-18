# HJ PREMIUM MARKET — Cloudflare migration

## Safety status
- This branch is an isolated migration preview. It does not replace the Railway production app.
- The preview Worker exposes only `/health` and migration metadata. Store APIs intentionally return HTTP 503 until ported and tested.
- Railway must remain online until data, uploads, Telegram, authentication, admin, orders, chat, notifications, PWA and APK routes have passed acceptance tests.

## Free resources
- Cloudflare Workers Free and D1 are used.
- R2 is intentionally not configured because account activation requires a payment method on this account.
- Do not add a payment method or upgrade a plan to continue this migration.

## Data migration
The legacy app stores its complete domain state in `data/db.json` and uploaded images in `data/uploads`. Export both from the Railway volume before any shutdown. Never commit production data or secrets to Git.
The initial D1 schema stores a lossless JSON snapshot in `app_state`; route-by-route migration and data validation must precede cutover.

## Required secrets (set only after implementation)
ADMIN_PASSWORD, SESSION_SECRET, TELEGRAM_BOT_TOKEN, BOT_API_SECRET, BOT_OWNER_ID, VAPID keys and Firebase credentials where applicable. Never place secrets in source control.

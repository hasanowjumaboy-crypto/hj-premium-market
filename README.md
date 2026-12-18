# HJ PREMIUM MARKET

Telegram Mini App / web shop built with Node.js and Express.

## Run locally

1. Install Node.js 20 or newer.
2. Run `npm install`.
3. Set the environment variables below.
4. Run `npm start`.
5. Open `http://localhost:3000`.

## Required environment variables

- `ADMIN_PASSWORD` — strong private password for `/admin`.
- `SESSION_SECRET` — long random secret used to sign admin sessions. Set it explicitly and keep it private.

## Optional environment variables

- `TELEGRAM_BOT_TOKEN` — bot token used to validate Telegram Mini App init data and operate the bot (`/start`, `/help`, Web App launch button).
- `CURRENCY` — currency label shown in the store (default: `сомони`).
- `DATA_DIR` — directory for the database and uploaded images.
- `PORT` — HTTP port (Railway provides this automatically).

## Railway deployment

1. Deploy this GitHub repository as a Node.js service.
2. Add a Railway Volume and mount it at `/data`.
3. Set `DATA_DIR=/data`.
4. Add `ADMIN_PASSWORD` and a long random `SESSION_SECRET`.
5. If using the Telegram Mini App, add `TELEGRAM_BOT_TOKEN` as a Railway secret variable. Never commit or share the token.
6. The service automatically registers its Telegram webhook at `/telegram/webhook` and configures the bot menu button to open the store. `/start` sends a welcome message with an **Открыть магазин** button.
7. Generate a public HTTPS domain and open `/health`. It should return JSON with `ok: true`.
8. Open `/admin` to sign in and manage products, categories, orders, and reviews.

The database is stored in `db.json` and product/profile images are stored in `uploads/` under `DATA_DIR`. A persistent Railway Volume is important: without it, data can be lost when the service is redeployed or its container is replaced.

## Customer privacy and admin access

- The customer storefront does not display a link to the admin panel.
- Admin API endpoints require a signed, expiring admin token.
- Customer profiles and orders are returned only to the matching device identity or validated Telegram user.
- Do not share `ADMIN_PASSWORD`, `SESSION_SECRET`, or `TELEGRAM_BOT_TOKEN`.


## Telegram bot setup

1. Create or open the bot in `@BotFather` and copy its API token.
2. In Railway, open the `hj-premium-market` service in the `production` environment, then **Variables**.
3. Add `TELEGRAM_BOT_TOKEN` with the token from BotFather and deploy the change.
4. After deployment, open the bot in Telegram and send `/start`. The bot should reply with an **Открыть магазин** button. The chat menu button is also configured automatically.

The webhook secret is derived server-side from `SESSION_SECRET`; no additional webhook secret variable is needed. The bot token is never written to logs or source files.

## VPS / Docker deployment

See [`VPS_MIGRATION.md`](./VPS_MIGRATION.md) for a Docker Compose deployment guide. Before deploying, set `APP_PUBLIC_URL` to the final public HTTPS URL. This is required so Telegram Mini App buttons, the webhook, web-push metadata and APK links point to the new host instead of the old Railway address.

The application and Docker tooling have no licence fee, but a VPS is normally paid hosting. No free provider can be assumed to offer permanent 24/7 operation. Keep the Railway service and its persistent volume until the VPS copy is tested and a verified backup exists.

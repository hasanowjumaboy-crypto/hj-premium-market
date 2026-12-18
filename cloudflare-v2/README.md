# HJ PREMIUM MARKET — Cloudflare Free rebuild

This is a clean v2 implementation track. It does not replace or deploy over the Railway production service.

## Target architecture

- Cloudflare Workers: API and Telegram webhook.
- Cloudflare Workers Static Assets: storefront and admin web app.
- Cloudflare D1: products, customers, carts, orders, reviews, chats, notifications and audit records.
- Product/customer uploads: D1 BLOB storage as a no-card fallback; enforce strict size and MIME limits. This is quota-limited and must be revisited if media volume grows.
- GitHub: source control and reproducible deployments.

No R2 dependency is allowed in this no-card design. No paid service or card-required product may be enabled without the owner's explicit approval.

## Important free-tier reality

This is designed for a $0 starting point, not unlimited capacity. Cloudflare Free currently has daily Worker request and CPU quotas; D1 has finite storage and read/write quotas. If traffic or uploaded media exceed those quotas, requests can be throttled or the system must be migrated/upgraded. Never promise infinite free hosting.

## Data safety

- Railway remains production until the replacement has passed acceptance tests.
- Never copy production secrets into Git.
- Never run destructive migration against the source.
- Import must be repeatable, validated and reversible.
- Keep an export path for D1 and media.
- Do not enable payments until the owner selects a payment provider.

## Environment secrets

Set only in the Cloudflare dashboard or Wrangler secrets:
- ADMIN_PASSWORD
- SESSION_SECRET
- TELEGRAM_BOT_TOKEN (optional until Telegram setup)
- BOT_API_SECRET (optional)
- WEB_PUSH_PUBLIC_KEY / WEB_PUSH_PRIVATE_KEY (optional)

## Setup

1. Create a new D1 database named `hj-premium-market-v2`.
2. Replace `database_id` in `wrangler.jsonc` with its ID.
3. Apply the schema: `npx wrangler d1 execute hj-premium-market-v2 --file=./schema.sql --remote`.
4. Add secrets with `npx wrangler secret put ...`.
5. Deploy from this directory only after local tests pass.

## Delivery gates

- [ ] Complete API parity against the existing Railway feature inventory.
- [ ] Storefront and admin UI rebuilt and responsive.
- [ ] Telegram Mini App signature validation and webhook tested.
- [ ] Upload limits, abuse controls and media export tested.
- [ ] Import/export verified against a disposable fixture.
- [ ] Security and regression tests pass.
- [ ] Owner approves cutover.

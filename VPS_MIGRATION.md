# HJ Premium Market — VPS deployment

This branch prepares a Docker-based deployment. It does not change Railway production.

## Requirements

- Ubuntu 24.04 LTS VPS
- Docker Engine and Docker Compose plugin
- A public IPv4 address
- DNS access for the store domain
- A domain name is strongly recommended for stable HTTPS and Telegram Mini App operation

## Data and secrets

The application stores its JSON database and uploaded product/profile images under `DATA_DIR`. The Compose file mounts `./data` at `/app/data`, so the persistent data survives container replacement.

Before first launch:
1. Create `.env` from `.env.example`.
2. Set a unique strong `ADMIN_PASSWORD` and random `SESSION_SECRET`.
3. Set `APP_PUBLIC_URL` to the final public HTTPS address of the VPS-hosted shop (for example, `https://shop.example.com`). This value is used by Telegram Mini App links, Telegram webhook registration, web-push subject and APK download links.
4. Add the Telegram bot token and other optional values only if used.
5. Never commit `.env`, database files, or uploaded images.

## Deploy

```bash
docker compose up -d --build
docker compose ps
docker compose logs --tail=100 hj-premium-market
curl -fsS http://127.0.0.1:3000/health
```

Put Nginx or Caddy in front of the app for HTTPS. The app is bound to localhost on port 3000 and should not be exposed directly to the public internet.

## Migration without downtime

1. Keep the current Railway service and its volume running.
2. Take a consistent backup of Railway's `/app/data` (database file and uploads); do not copy a live `db.json` while writes are occurring.
3. Transfer that backup to the VPS `./data` directory and verify file ownership and contents.
4. Configure secrets independently on the VPS; do not copy secret values into Git.
5. Start the VPS copy and test storefront, admin login, catalog, cart, orders, uploads, Telegram webhook and push notifications. If Telegram is enabled, the bot webhook is automatically registered against `APP_PUBLIC_URL` on startup.
6. Lower DNS TTL before cutover. Switch the domain only after successful tests.
7. Keep Railway running during the DNS propagation and rollback window. Do not delete its volume or service until the new host has been stable and backups verified.

## Important

The shop uses a JSON file database (`db.json`) and uploads under `DATA_DIR`; the current Railway volume is mounted at `/app/data`. Firebase Admin is also an application dependency. Verify the existing Firebase configuration and all optional integrations before cutover. Backups are mandatory: a VPS is not an automatic backup service.

## Cost and availability

Docker, Node.js, Nginx/Caddy and the application code can be used without software licence fees. The VPS itself, domain renewal (if used), backups and any paid third-party messaging services are separate costs. A free VPS with guaranteed 24/7 uptime and permanent availability is not something this project can promise. Do not shut down Railway until the VPS has been paid for, configured, tested and the data has been migrated and backed up.

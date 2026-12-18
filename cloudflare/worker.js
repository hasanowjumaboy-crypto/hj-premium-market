const json = (data, status = 200) => new Response(JSON.stringify(data), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff" } });

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      try {
        await env.DB.prepare("SELECT 1 AS connected").first();
        const row = await env.DB.prepare("SELECT value FROM app_state WHERE key = 'store'").first();
        return json({
          ok: true,
          service: "HJ PREMIUM MARKET",
          platform: "Cloudflare Workers",
          database: true,
          dataImported: Boolean(row),
          mode: "migration-preview"
        });
      } catch {
        return json({ ok: false, service: "HJ PREMIUM MARKET", platform: "Cloudflare Workers", database: false, mode: "migration-preview" }, 503);
      }
    }
    if (request.method === "GET" && url.pathname === "/api/config") {
      return json({ currency: "TJS", statuses: ["Новый", "Подтверждён", "Собирается", "Собран", "Отправлен", "В пути", "Доставлен", "Отменён"], telegram: false, migration: "pending" });
    }
    if (url.pathname.startsWith("/api/") || url.pathname === "/telegram/webhook") {
      return json({ error: "Магазин ещё переносится. Основной магазин продолжает работать на прежнем сервере." }, 503);
    }
    return new Response("HJ PREMIUM MARKET — migration preview. Main store remains on Railway.", { headers: { "content-type": "text/plain; charset=utf-8" } });
  }
};

const json = (data, status = 200, headers = {}) => new Response(JSON.stringify(data), {
  status,
  headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...headers }
});
const now = () => new Date().toISOString();
const id = () => crypto.randomUUID();
const text = (value, max = 5000) => String(value ?? "").trim().slice(0, max);
const safeJson = (value, fallback) => { try { return JSON.parse(value); } catch { return fallback; } };

async function hmac(secret, value) {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(value)));
}
const b64url = bytes => btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const fromB64url = value => Uint8Array.from(atob(value.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((value.length + 3) % 4)), c => c.charCodeAt(0));
const hex = bytes => [...bytes].map(x => x.toString(16).padStart(2, "0")).join("");
const equal = (a, b) => { if (a.length !== b.length) return false; let d = 0; for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i); return d === 0; };

async function issueAdminToken(env) {
  const payload = b64url(new TextEncoder().encode(JSON.stringify({ role: "admin", exp: Math.floor(Date.now() / 1000) + 8 * 60 * 60 })));
  return payload + "." + b64url(await hmac(env.SESSION_SECRET, payload));
}
async function isAdmin(request, env) {
  const token = (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, "");
  const [payload, signature, extra] = token.split(".");
  if (!payload || !signature || extra || !env.SESSION_SECRET) return false;
  const expected = b64url(await hmac(env.SESSION_SECRET, payload));
  if (!equal(signature, expected)) return false;
  try { const data = JSON.parse(new TextDecoder().decode(fromB64url(payload))); return data.role === "admin" && data.exp > Date.now() / 1000; } catch { return false; }
}
async function requireAdmin(request, env) { return await isAdmin(request, env); }

async function verifyTelegramInitData(initData, botToken) {
  if (!initData || !botToken) return null;
  const params = new URLSearchParams(initData);
  const received = params.get("hash");
  if (!received) return null;
  params.delete("hash");
  const check = [...params.entries()].sort(([a], [b]) => a.localeCompare(b)).map(([k, v]) => k + "=" + v).join("\n");
  const secret = await hmac("WebAppData", botToken);
  const key = await crypto.subtle.importKey("raw", secret, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const signature = hex(new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(check))));
  if (!equal(signature, received)) return null;
  const authDate = Number(params.get("auth_date") || 0);
  if (!authDate || Math.abs(Date.now() / 1000 - authDate) > 86400) return null;
  return safeJson(params.get("user"), null);
}

async function customerUid(request, env) {
  const initData = request.headers.get("x-telegram-init-data") || "";
  const tg = await verifyTelegramInitData(initData, env.TELEGRAM_BOT_TOKEN);
  if (tg?.id) return "tg:" + String(tg.id);
  const device = text(request.headers.get("x-device-id"), 120);
  if (device) return "dev:" + device;
  return null;
}
async function ensureCustomer(env, uid, telegramUser = null) {
  await env.DB.prepare(
    "INSERT OR IGNORE INTO customers(uid, telegram_id, telegram_username, name) VALUES(?,?,?,?)"
  ).bind(uid, telegramUser?.id ? String(telegramUser.id) : null, telegramUser?.username || null,
    [telegramUser?.first_name, telegramUser?.last_name].filter(Boolean).join(" ")).run();
}

async function route(request, env) {
  const url = new URL(request.url);
  const path = url.pathname;
  const method = request.method;
  if (path === "/health" && method === "GET") {
    const row = await env.DB.prepare("SELECT 1 AS ok").first();
    return json({ ok: row?.ok === 1, service: "hj-premium-market-v2", time: now() });
  }
  if (path === "/api/config" && method === "GET") {
    return json({ storeName: env.PUBLIC_STORE_NAME || "HJ PREMIUM MARKET", currency: env.STORE_CURRENCY || "сомони", telegramEnabled: Boolean(env.TELEGRAM_BOT_TOKEN) });
  }
  if (path === "/api/categories" && method === "GET") {
    const { results } = await env.DB.prepare("SELECT id,name,slug,sort_order AS sortOrder FROM categories WHERE active=1 ORDER BY sort_order,name").all();
    return json(results);
  }
  if (path === "/api/products" && method === "GET") {
    const category = url.searchParams.get("category");
    const q = text(url.searchParams.get("q"), 100);
    const sql = "SELECT id,category_id AS categoryId,name,description,price,old_price AS oldPrice,currency,image_url AS imageUrl,images_json AS imagesJson,attributes_json AS attributesJson,stock FROM products WHERE active=1 AND (? IS NULL OR category_id=?) AND (?='' OR name LIKE ? OR description LIKE ?) ORDER BY sort_order,created_at DESC LIMIT 100";
    const { results } = await env.DB.prepare(sql).bind(category, category, q, "%" + q + "%", "%" + q + "%").all();
    return json(results.map(p => ({ ...p, images: safeJson(p.imagesJson, []), attributes: safeJson(p.attributesJson, {}) })));
  }
  if (path === "/api/admin/login" && method === "POST") {
    if (!env.ADMIN_PASSWORD || !env.SESSION_SECRET) return json({ error: "Admin secrets are not configured" }, 503);
    const body = await request.json().catch(() => ({}));
    if (!equal(text(body.password, 200), env.ADMIN_PASSWORD)) return json({ error: "Неверный пароль" }, 401);
    return json({ token: await issueAdminToken(env), expiresIn: 28800 });
  }
  if (path.startsWith("/api/admin/")) {
    if (!(await requireAdmin(request, env))) return json({ error: "Требуется вход администратора" }, 401);
    if (path === "/api/admin/stats" && method === "GET") {
      const [products, orders, customers, reviews] = await Promise.all([
        env.DB.prepare("SELECT COUNT(*) AS n FROM products").first(),
        env.DB.prepare("SELECT COUNT(*) AS n FROM orders").first(),
        env.DB.prepare("SELECT COUNT(*) AS n FROM customers").first(),
        env.DB.prepare("SELECT COUNT(*) AS n FROM reviews WHERE status='pending'").first()
      ]);
      return json({ products: products.n, orders: orders.n, customers: customers.n, pendingReviews: reviews.n });
    }
    return json({ error: "Admin endpoint is not implemented yet" }, 501);
  }

  const uid = await customerUid(request, env);
  if (path.startsWith("/api/") && !uid && !["/api/config", "/api/categories", "/api/products"].includes(path)) {
    return json({ error: "Требуется идентификация покупателя" }, 401);
  }
  if (uid) await ensureCustomer(env, uid);

  if (path === "/api/profile" && method === "GET") {
    const profile = await env.DB.prepare("SELECT uid,name,phone,email,profile_json AS profileJson FROM customers WHERE uid=?").bind(uid).first();
    return json(profile || {});
  }
  if (path === "/api/profile" && method === "PUT") {
    const body = await request.json().catch(() => ({}));
    await env.DB.prepare("UPDATE customers SET name=?,phone=?,email=?,profile_json=?,updated_at=? WHERE uid=?")
      .bind(text(body.name, 120), text(body.phone, 40), text(body.email, 160), JSON.stringify(body.profile || {}), now(), uid).run();
    return json({ ok: true });
  }
  if (path === "/api/cart" && method === "GET") {
    const row = await env.DB.prepare("SELECT items_json FROM carts WHERE uid=?").bind(uid).first();
    return json({ items: safeJson(row?.items_json, []) });
  }
  if (path === "/api/cart" && method === "PUT") {
    const body = await request.json().catch(() => ({}));
    const items = Array.isArray(body.items) ? body.items.slice(0, 100) : [];
    await env.DB.prepare("INSERT INTO carts(uid,items_json,updated_at) VALUES(?,?,?) ON CONFLICT(uid) DO UPDATE SET items_json=excluded.items_json,updated_at=excluded.updated_at")
      .bind(uid, JSON.stringify(items), now()).run();
    return json({ ok: true });
  }
  if (path === "/api/orders" && method === "GET") {
    const { results } = await env.DB.prepare("SELECT * FROM orders WHERE uid=? ORDER BY created_at DESC LIMIT 100").bind(uid).all();
    return json(results);
  }
  if (path === "/api/orders" && method === "POST") {
    const body = await request.json().catch(() => ({}));
    const items = Array.isArray(body.items) ? body.items.slice(0, 50) : [];
    if (!items.length) return json({ error: "Корзина пуста" }, 400);
    const ids = items.map(x => text(x.productId || x.id, 80));
    const placeholders = ids.map(() => "?").join(",");
    const { results: products } = await env.DB.prepare("SELECT id,name,price,currency FROM products WHERE active=1 AND id IN (" + placeholders + ")").bind(...ids).all();
    const byId = new Map(products.map(p => [p.id, p]));
    const normalized = [];
    let total = 0;
    for (const item of items) {
      const p = byId.get(text(item.productId || item.id, 80));
      const qty = Math.max(1, Math.min(99, Number(item.qty) || 1));
      if (!p) return json({ error: "Один из товаров больше недоступен" }, 409);
      normalized.push({ productId: p.id, name: p.name, price: p.price, qty, size: text(item.size, 40) });
      total += p.price * qty;
    }
    const orderId = id();
    await env.DB.prepare("INSERT INTO orders(id,uid,customer_name,phone,address,comment,items_json,total,currency,source,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)")
      .bind(orderId, uid, text(body.name, 120), text(body.phone, 40), text(body.address, 500), text(body.comment, 1000), JSON.stringify(normalized), total, products[0]?.currency || "сомони", text(body.source, 40) || "web", now(), now()).run();
    await env.DB.prepare("INSERT INTO notifications(id,uid,type,title,body,data_json,created_at) VALUES(?,?,?,?,?,?,?)")
      .bind(id(), uid, "order", "Заказ принят", "Заказ №" + orderId, JSON.stringify({ orderId }), now()).run();
    return json({ ok: true, orderId, total }, 201);
  }

  return null;
}

export default {
  async fetch(request, env) {
    try {
      const response = await route(request, env);
      if (response) return response;
      if (new URL(request.url).pathname.startsWith("/api/")) return json({ error: "Not found" }, 404);
      return env.ASSETS.fetch(request);
    } catch (error) {
      console.error("request_failed", error?.message || "unknown");
      return json({ error: "Внутренняя ошибка сервера" }, 500);
    }
  }
};

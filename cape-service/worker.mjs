import minecraftKeys from "./minecraft-keys.mjs";
const UUID = /^[0-9a-f]{32}$/;
const names = new Set(["midnight","crimson","void","frost","aurora","relic","pixel",""]);
const reply = (body, status = 200) => Response.json(body, {
  status, headers: { "cache-control": "no-store", "x-content-type-options": "nosniff" }
});

function validCape(cape) {
  return typeof cape === "string" && (names.has(cape) || /^hd:[0-9a-f]{64}$/.test(cape) ||
    (cape.length === 10928 && /^raw:[A-Za-z0-9+/]{10923}=$/.test(cape)));
}

function bytes(base64) {
  return Uint8Array.from(atob(base64),c=>c.charCodeAt(0));
}

async function verifySignature(spki,hash,sig,data) {
  const key=await crypto.subtle.importKey("spki",spki,{name:"RSASSA-PKCS1-v1_5",hash},false,["verify"]);
  return crypto.subtle.verify("RSASSA-PKCS1-v1_5",key,sig,data);
}

// Minecraft profile certificate V2 binds the UUID, expiration in milliseconds and DER key.
export async function authorized(body, roots) {
  const {id, time, cape, expires, key, certificate, signature}=body;
  if (!Number.isSafeInteger(expires) || expires<=Date.now() ||
      ![key,certificate,signature].every(v=>typeof v==="string" && v.length>0 && v.length<=1024)) return false;
  try {
    const spki=bytes(key);
    const payload=new Uint8Array(24+spki.length);
    payload.set(id.match(/../g).map(hex=>parseInt(hex,16)));
    new DataView(payload.buffer).setBigInt64(16,BigInt(expires));
    payload.set(spki,24);
    for (const root of roots) {
      if (await verifySignature(bytes(root),"SHA-1",bytes(certificate),payload)) {
        const message=new TextEncoder().encode(["aether-cape-v2",id,time,cape].join("\n"));
        return await verifySignature(spki,"SHA-256",bytes(signature),message);
      }
    }
  } catch { return false; }
  return false;
}

// Minecraft's legacy UUID mapping is only an address. Ownership is checked separately.
async function offlineId(name) {
  const input = new TextEncoder().encode("OfflinePlayer:"+name);
  const hash = new Uint8Array(await crypto.subtle.digest("MD5",input));
  hash[6]=(hash[6]&15)|48;
  hash[8]=(hash[8]&63)|128;
  return Array.from(hash,n=>n.toString(16).padStart(2,"0")).join("");
}

// Store the signed content ID in the profile and fetch the lossless pixels only on changes.
async function save(db, statement, body, offline) {
  const {id,cape,time,media}=body;
  const table=offline ? "offline_capes" : "capes";
  const matches="EXISTS(SELECT 1 FROM "+table+" WHERE uuid=? AND updated=? AND cape=?)";
  const batch=[statement,db.prepare("DELETE FROM cape_media WHERE uuid=? AND "+matches).bind(id,id,time,cape)];
  if (cape.startsWith("hd:")) {
    if (typeof media!=="string" || media.length<24 || media.length>5600000 || media.length%4) return reply({},400);
    const digest=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(media));
    const hash=Array.from(new Uint8Array(digest),v=>v.toString(16).padStart(2,"0")).join("");
    if (cape!=="hd:"+hash) return reply({},400);
    let head;
    try { head=bytes(media.slice(0,16)); } catch { return reply({},400); }
    const header=new DataView(head.buffer);
    const w=header.getUint16(4),h=header.getUint16(6),frames=header.getUint16(8);
    if (header.getUint32(0)!==0x41455431 || w<16 || h<8 || w>1024 || h>1024 ||
        frames<1 || frames>64 || w*h*frames>4194304) return reply({},400);
    for(let i=0;i<media.length;i+=240000) {
      batch.push(db.prepare("INSERT INTO cape_media(uuid,part,version,data) SELECT ?,?,?,? WHERE "+matches)
        .bind(id,i/240000,cape,media.slice(i,i+240000),id,time,cape));
    }
  }
  const [result]=await db.batch(batch);
  return result.meta.changes ? reply({ok:true}) : reply({},409);
}

async function offlineUpdate(body,db) {
  const {id,name,key,signature,time,cape}=body;
  if (typeof name!=="string" || !/^[A-Za-z0-9_]{3,16}$/.test(name) || id[12]!=="3" ||
      typeof key!=="string" || key.length!==392 || typeof signature!=="string" || signature.length!==344)
    return reply({},400);
  if (await offlineId(name)!==id) return reply({},403);
  const message=new TextEncoder().encode(["aether-offline-v1",id,time,cape].join("\n"));
  try {
    if (!await verifySignature(bytes(key),"SHA-256",bytes(signature),message)) return reply({},403);
  } catch { return reply({},403); }
  // Use a single atomic statement even when two clients attempt the first claim together.
  const update=cape==="" ?
    db.prepare("UPDATE offline_capes SET cape='',owner='',updated=? WHERE uuid=? AND owner=? AND updated<?")
      .bind(time,id,key,time) :
    db.prepare("INSERT INTO offline_capes(uuid,owner,cape,updated) VALUES(?,?,?,?) "+
      "ON CONFLICT(uuid) DO UPDATE SET owner=excluded.owner,cape=excluded.cape,updated=excluded.updated "+
      "WHERE (owner=excluded.owner OR owner='') AND updated < excluded.updated")
      .bind(id,key,cape,time);
  return save(db,update,body,true);
}

export async function handle(request, env, roots=minecraftKeys) {
  const path = new URL(request.url).pathname;
  if (path === "/health" && request.method === "GET") return reply({service:"aether-capes", version:4});
  const presenceRoutes = ["/v1/presence/heartbeat","/v1/presence/leave","/v1/presence/read"];
  if (request.method !== "POST" || (!["/v1/read","/v1/media","/v1/share","/v1/offline"].includes(path) && !presenceRoutes.includes(path))) return reply({},404);
  const read = path === "/v1/read" || path === "/v1/media" || path === "/v1/presence/read";
  const length = Number(request.headers.get("content-length"));
  if (!Number.isInteger(length) || length < 2 || length > (read ? 1300 : 5620000)) return reply({},413);
  if (request.headers.get("content-type") !== "application/json") return reply({},415);
  const key = request.headers.get("CF-Connecting-IP") || "local";
  if (!(await (read ? env.READS : env.WRITES).limit({key})).success) return reply({},429);
  let body;
  try { body = await request.json(); } catch { return reply({},400); }
  if (path === "/v1/presence/heartbeat") {
    if (!UUID.test(body?.id)) return reply({}, 400);
    const now = Date.now();
    await env.DB.batch([
      env.DB.prepare("INSERT INTO active_players(uuid,last_seen) VALUES(?,?) ON CONFLICT(uuid) DO UPDATE SET last_seen=excluded.last_seen").bind(body.id, now),
      env.DB.prepare("DELETE FROM active_players WHERE last_seen < ?").bind(now - 120000)
    ]);
    return reply({ok:true});
  }
  if (path === "/v1/presence/leave") {
    if (!UUID.test(body?.id)) return reply({}, 400);
    await env.DB.prepare("DELETE FROM active_players WHERE uuid=?").bind(body.id).run();
    return reply({ok:true});
  }
  if (path === "/v1/presence/read") {
    if (!Array.isArray(body) || !body.length || body.length > 32 ||
        !body.every(id => typeof id === "string" && UUID.test(id))) return reply({}, 400);
    const ids = [...new Set(body)];
    const marks = ids.map(() => "?").join(",");
    const cutoff = Date.now() - 120000;
    const {results} = await env.DB.prepare("SELECT uuid FROM active_players WHERE last_seen >= ? AND uuid IN (" + marks + ")").bind(cutoff, ...ids).all();
    return reply(Object.fromEntries(results.map(row => [row.uuid, true])));
  }
  if (path==="/v1/media") {
    if (!UUID.test(body?.id) || !/^hd:[0-9a-f]{64}$/.test(body?.cape)) return reply({},400);
    const {results}=await env.DB.prepare("SELECT data FROM cape_media WHERE uuid=? AND version=? ORDER BY part")
      .bind(body.id,body.cape).all();
    return results.length ? reply({media:results.map(x=>x.data).join("")}) : reply({},404);
  }
  if (read) {
    if (!Array.isArray(body) || !body.length || body.length > 32 ||
        !body.every(id => typeof id === "string" && UUID.test(id))) return reply({},400);
    const ids = [...new Set(body)];
    const marks=ids.map(()=>"?").join(",");
    const sql="SELECT uuid,cape FROM offline_capes WHERE cape<>'' AND uuid IN ("+marks+") "+
      "UNION ALL SELECT uuid,cape FROM capes WHERE cape<>'' AND uuid IN ("+marks+")";
    const {results} = await env.DB.prepare(sql).bind(...ids,...ids).all();
    return reply(Object.fromEntries(results.map(row => [row.uuid,row.cape])));
  }
  const {id,time,cape}=body || {};
  if (typeof id !== "string" || !UUID.test(id) ||
      !Number.isSafeInteger(time) || Math.abs(Date.now()-time)>90000 || !validCape(cape)) return reply({},400);
  if (path==="/v1/offline") return offlineUpdate(body,env.DB);
  if (!await authorized(body,roots)) return reply({},403);
  const update = env.DB.prepare(
    "INSERT INTO capes(uuid,cape,updated) VALUES(?,?,?) ON CONFLICT(uuid) DO UPDATE SET cape=excluded.cape, updated=excluded.updated WHERE updated < excluded.updated"
  ).bind(id,cape,time);
  return save(env.DB,update,body,false);
}

export default {
  async fetch(request, env) {
    try { return await handle(request,env); }
    catch { return reply({},503); }
  }
};

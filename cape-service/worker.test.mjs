import {Miniflare,convertV4MiniflareOptions} from "miniflare";
import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { readFileSync, mkdirSync } from "node:fs";
import {generateKeyPairSync, sign, createHash} from "node:crypto";
import { handle } from "./worker.mjs";

mkdirSync(".wrangler/test-cache/miniflare-CacheObject",{recursive:true});

test("verified publication, replacement, validation, replay and removal", async () => {
  const sql = new DatabaseSync(":memory:");
  sql.exec(readFileSync(new URL("./schema.sql",import.meta.url),"utf8"));
  const limiter = {limit:async()=>({success:true})};
  const env = {READS:limiter,WRITES:limiter,DB:{
    batch:statements=>Promise.all(statements.map(s=>s.run())),
    prepare:query=>({bind:(...args)=>({
      run:()=>({meta:sql.prepare(query).run(...args)}),
      all:()=>({results:sql.prepare(query).all(...args)})
    })})
  }};
  const id = "a".repeat(32);
  const root=generateKeyPairSync("rsa",{modulusLength:2048});
  const user=generateKeyPairSync("rsa",{modulusLength:2048});
  const spki=pair=>pair.publicKey.export({type:"spki",format:"der"});
  const roots=[spki(root).toString("base64")];
  const expires=Date.now()+60000;
  const expiry=Buffer.alloc(8);
  expiry.writeBigInt64BE(BigInt(expires));
  const cert=sign("RSA-SHA1",Buffer.concat([Buffer.from(id,"hex"),expiry,spki(user)]),root.privateKey);
  const body={id,time:Date.now(),cape:"frost",expires,key:spki(user).toString("base64"),certificate:cert.toString("base64")};
  function authorize() {
    body.signature=sign("RSA-SHA256",Buffer.from(["aether-cape-v2",id,body.time,body.cape].join("\n")),user.privateKey).toString("base64");
  }
  function post(path, data) {
    const payload=JSON.stringify(data);
    return handle(new Request("https://example.com/v1/"+path,{method:"POST",body:payload,
      headers:{"Content-Type":"application/json","Content-Length":String(payload.length)}}),env,roots);
  }
  const read=async()=> (await post("read",[id])).json();
  const write=async data=>(await post("share",data)).status;
  assert.equal(await write(body),403);
  authorize();
  // Also exercise the Web Crypto implementation used by the deployed Worker.
  const mf = new Miniflare(convertV4MiniflareOptions({cachePersist:".wrangler/test-cache",workers:[{name:"cape-test",cache:false,modules:[
    {type:"ESModule",path:"test-entry.mjs",contents:`
      import {authorized} from "./worker.mjs";
      export default {async fetch(request) {
        return Response.json(await authorized(await request.json(),${JSON.stringify(roots)}));
      }};
    `},
    {type:"ESModule",path:"worker.mjs"},
    {type:"ESModule",path:"minecraft-keys.mjs"}
  ],compatibilityDate:"2026-01-01"}]}));
  try {
    const result=await mf.dispatchFetch("https://example.com",{method:"POST",body:JSON.stringify(body)});
    assert.equal(await result.json(),true);
  } finally { await mf.dispose(); }
  assert.equal(await write({...body,cape:"relic"}),403);
  assert.equal(await write({...body,id:"f".repeat(32)}),403);
  assert.equal(await write({...body,expires:1}),403);
  assert.equal(await write(body),200);
  assert.deepEqual(await read(),{[id]:"frost"});
  assert.equal(await write(body),409);
  assert.equal(await write({...body,cape:"local:path.png"}),400);
  assert.equal(await write({...body,cape:"raw:abc"}),400);
  assert.equal(await write({...body,time:0}),400);
  for(const cape of ["raw:"+Buffer.alloc(8192,234).toString("base64"),""]) {
    body.cape=cape;
    body.time++;
    authorize();
    assert.equal(await write(body),200);
    assert.deepEqual(await read(),cape ? {[id]:cape} : {});
  }
  assert.equal((await post("read",Array(33).fill(id))).status,400);
  sql.close();
});

test("offline first claim, owner changes, release and identity separation on workerd",async()=>{
  const mf=new Miniflare(convertV4MiniflareOptions({cachePersist:".wrangler/test-cache",workers:[{
    name:"cape-offline",cache:false,d1Databases:["DB"],compatibilityDate:"2026-01-01",
    modules:[
      {type:"ESModule",path:"local.mjs",contents:`
        import {handle} from "./worker.mjs";
        const limiter={limit:async()=>({success:true})};
        export default {fetch(request,env) {
          return handle(request,{DB:env.DB,READS:limiter,WRITES:limiter});
        }};
      `},
      {type:"ESModule",path:"worker.mjs"},
      {type:"ESModule",path:"minecraft-keys.mjs"}
    ]
  }]}));
  try {
    const db=await mf.getD1Database("DB");
    for(const stmt of readFileSync("schema.sql","utf8").split(";")) if(stmt.trim()) await db.prepare(stmt).run();
    const name="TestCape";
    const hash=createHash("md5").update("OfflinePlayer:"+name).digest();
    hash[6]=hash[6]&15|48;
    hash[8]=hash[8]&63|128;
    const id=hash.toString("hex");
    const alice=generateKeyPairSync("rsa",{modulusLength:2048});
    const bob=generateKeyPairSync("rsa",{modulusLength:2048});
    let clock=Date.now();
    const body=(pair,cape)=>{
      const time=++clock;
      const key=pair.publicKey.export({type:"spki",format:"der"}).toString("base64");
      const signature=sign("RSA-SHA256",Buffer.from(["aether-offline-v1",id,time,cape].join("\n")),pair.privateKey).toString("base64");
      return {id,name,time,key,signature,cape};
    };
    const post=(data,path="offline")=>mf.dispatchFetch("https://local/v1/"+path,{method:"POST",
      headers:{"Content-Type":"application/json"},body:JSON.stringify(data)});
    const publish=async data=>(await post(data)).status;
    const first=body(alice,"aurora");
    assert.equal(await publish(first),200);
    assert.equal(await publish(first),409);
    assert.equal(await publish(body(bob,"frost")),409);
    assert.equal(await publish(body(bob,"")),409);
    assert.equal(await publish({...body(alice,"frost"),name:"OtherPlayer"}),403);
    assert.equal(await publish({...body(alice,"frost"),id:"a".repeat(32)}),400);
    assert.equal(await publish({...body(alice,"frost"),cape:"void"}),403);
    assert.equal((await post(first,"share")).status,403);
    assert.deepEqual(await (await post([id],"read")).json(),{[id]:"aurora"});
    const pixels=Buffer.alloc(450000,17);
    pixels.writeUInt32BE(0x41455431); pixels.writeUInt16BE(512,4); pixels.writeUInt16BE(256,6); pixels.writeUInt16BE(2,8);
    const media=pixels.toString("base64");
    const cape="hd:"+createHash("sha256").update(media).digest("hex");
    assert.equal(await publish({...body(alice,cape),media:media.slice(4)}),400);
    assert.equal(await publish({...body(alice,cape),media}),200);
    assert.equal(await publish(body(bob,"void")),409);
    assert.deepEqual(await (await post({id,cape},"media")).json(),{media});
    assert.equal(await publish(body(alice,"relic")),200);
    assert.equal((await post({id,cape},"media")).status,404);
    assert.equal(await publish(body(alice,"")),200);
    assert.deepEqual(await (await post([id],"read")).json(),{});
    assert.equal(await publish(body(bob,"void")),200);
  } finally { await mf.dispose(); }
});

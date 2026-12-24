import {DatabaseSync} from "node:sqlite";
import {readFileSync} from "node:fs";
import {randomBytes} from "node:crypto";

// Estimate space using the registry schema, including profile ownership and SQLite overflow pages.
for (const [label,offline,bytes] of [
  ["Microsoft built-in",false,0],["Offline built-in",true,0],["Old raw",true,10928],
  ["GIF sample",true,25404],["HD sample",true,436308],["Average 100 KiB",true,102400],
  ["Max upload",true,5600000]]) {
  const db=new DatabaseSync(":memory:");
  db.exec(readFileSync(new URL("../schema.sql",import.meta.url),"utf8"));
  const size=()=>db.prepare("SELECT page_count * page_size AS total FROM pragma_page_count(),pragma_page_size()").get().total;
  const base=size();
  const profile=db.prepare(offline?"INSERT INTO offline_capes VALUES(?,?,?,?)":"INSERT INTO capes VALUES(?,?,?)");
  const media=db.prepare("INSERT INTO cape_media VALUES(?,?,?,?)");
  const n=bytes>10928 ? Math.ceil(32000000/bytes) : 4000;
  const version="hd:"+"f".repeat(64);
  db.exec("BEGIN");
  for(let i=0;i<n;i++) {
    const id=randomBytes(16).toString("hex").replace(/^(.{12})./,"$1"+"3");
    const cape=bytes===0?"aurora":bytes===10928?"r".repeat(bytes):version;
    if (offline) profile.run(id,"p".repeat(392),cape,Date.now());
    else profile.run(id,cape,Date.now());
    if(bytes>10928) for(let at=0;at<bytes;at+=240000) media.run(id,at/240000,version,"a".repeat(Math.min(bytes-at,240000)));
  }
  db.exec("COMMIT");
  const cost=(size()-base)/n;
  console.log(label,Math.ceil(cost),"bytes per profile,", Math.floor(400000000/cost),"profiles at 80% of 500 MB");
  db.close();
}

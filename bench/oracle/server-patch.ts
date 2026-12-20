// Verify a NeoForge server installation independently of any mod-supplied
// enum extensions. The server adapter supplies its existing zip reader.
import assert from "node:assert/strict";
import {mkdtempSync} from "node:fs";
import {join,resolve} from "node:path";
import {hash} from "./evidence";
import {workspace} from "./workspace";

type Zip = (bytes:Buffer)=>{name:string,read:()=>Buffer}[];
const release = {
  minecraft:"1.21.1", version:"neoforge-21.1.233",
  installer:"311475c8315ed0be6b5f1dbbf5a377b6c0976457c0bd5aa6d19b0fe25fd77148",
  mapped:"9bd927a24ab62f15caa9caa6db13d98317169100dc12595637cf93b7f83e7b3e",
  universal:"ff997bfd7db9735755545a0d073bfb56bef55a8c9dd17bc1bba215a5dd55fc0d",
  loader:"182fcee7ed6e2be4c815bd08d2c766d355c58ab1e227b6ffd84ed26a0f71b6d6",
  clean:"26ca9c40d7e1681190b428583c38816852218e78df3f8bdb60a59a78503aec71",
  patcher:"9d73d565b775c8ec9da83da6d2a25454c7aad95eba22f64def9261f214cc49ba",
};

function coordinate(s:string) {
  const m = /^\[([\w.]+):([\w.-]+):([\w.-]+):([\w.-]+)\]$/.exec(s);
  assert(m && !s.includes(".."),"Invalid installer coordinate");
  const [,group,id,version,kind] = m;
  return group.replaceAll(".","/")+"/"+id+"/"+version+"/"+id+"-"+version+"-"+kind+".jar";
}

export function validateProvider(libraries:string, declaration:string) {
  const pins = new Set(libraries.split(/\r?\n/).map(row=>row.split("\t")[0]));
  assert.equal(declaration,release.mapped,"Wrong game mappings");
  assert(pins.has(release.universal) && pins.has(release.loader),"Different NeoForge or FML provider");
}

export async function verifyServerPatch(root:string, libraries:string, declarations:string, zip:Zip) {
  validateProvider(libraries,declarations.split("\t")[0]);
  const read = async (path:string,expected?:string)=>{
    const data = Buffer.from(await Bun.file(path).bytes());
    if (expected) assert.equal(hash(data),expected,"Changed server input "+path);
    return data;
  };
  const installer = zip(await read(resolve(root,"installer.jar"),release.installer));
  const member = (name:string)=>{
    const entries = installer.filter(e=>e.name===name);
    assert.equal(entries.length,1,"Missing or ambiguous "+name);
    return entries[0].read();
  };
  const profile = JSON.parse(member("install_profile.json").toString());
  assert.equal(profile.minecraft,release.minecraft);
  assert.equal(profile.version,release.version);
  const processor = profile.processors.at(-1);
  assert.deepEqual(processor.args,["--clean","{MC_SRG}","--output","{PATCHED}","--apply","{BINPATCH}"]);
  const library = (name:string)=>resolve(root,"libraries",coordinate(name));
  const clean = library(profile.data.MC_SRG.server);
  const path = library(profile.data.PATCHED.server);
  const tool = library("["+processor.jar+"]");
  const work = mkdtempSync(join(workspace.server,".runs","server-patch-"));
  // Execute a verified private copy. Do not run the installation's scripts.
  await Bun.write(join(work,"patcher.jar"),await read(tool,release.patcher));
  await Bun.write(join(work,"clean.jar"),await read(clean,release.clean));
  await Bun.write(join(work,"patch.lzma"),member(profile.data.BINPATCH.server.slice(1)));
  const p = Bun.spawnSync(["java","-jar","patcher.jar","--clean","clean.jar","--output","output.jar","--apply","patch.lzma"],{cwd:work});
  assert(p.success,p.stderr.toString()+p.stdout.toString());
  const classes = (data:Buffer)=>{
    const names = new Map<string,string>();
    for (const e of zip(data)) if (e.name.endsWith(".class")) {
      assert(!names.has(e.name),"Duplicate class "+e.name);
      names.set(e.name,hash(e.read()));
    }
    assert(names.size,"No patched classes");
    return names;
  };
  const installed = await read(path);
  const expected = classes(await read(join(work,"output.jar")));
  assert.deepEqual(classes(installed),expected,"Installed classes disagree with the original server patcher");
  const proof = {path,digest:hash(installed),classes:expected.size,installer:release.installer,
    version:release.version,side:"server",libraryDigest:hash(libraries),declarationDigest:release.mapped};
  await Bun.write(join(work,"proof.json"),JSON.stringify(proof,null,2));
  return proof;
}

// Compared by installed_codec_providers on both ordered library sets.
// Reuse across packs is allowed only with the same game, DFU and JDK bytes.
export function verifiedGameFields(libraries:string,declaration:string) {
  const pins = new Set(libraries.split(/\r?\n/).map(row=>row.split("\t")[0]));
  if (declaration!==release.mapped ||
      !pins.has("ffc138bc2596c291781b0d5e211ccac51f0f2345f27fc2742f335cedf7e2870d") ||
      !pins.has("ac2ca58dc79698741816ed5db6ce50e489852c7d5d05cffcbfcf5315e029fb80")) return [];
  return [{owner:"net/minecraft/world/phys/Vec3",name:"CODEC",desc:"Lcom/mojang/serialization/Codec;"}];
}

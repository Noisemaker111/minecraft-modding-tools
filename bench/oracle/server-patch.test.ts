import {expect,test} from "bun:test";
import {validateProvider,verifiedGameFields,verifyServerPatch} from "./server-patch";
import {mkdtempSync,rmSync} from "node:fs";
import {tmpdir} from "node:os";
import {join} from "node:path";

const game="9bd927a24ab62f15caa9caa6db13d98317169100dc12595637cf93b7f83e7b3e";
const loader="182fcee7ed6e2be4c815bd08d2c766d355c58ab1e227b6ffd84ed26a0f71b6d6";
const universal="ff997bfd7db9735755545a0d073bfb56bef55a8c9dd17bc1bba215a5dd55fc0d";
const pins=loader+"\tloader.jar\n"+universal+"\tuniversal.jar";

test("reject a changed installation before invoking any processor",async()=>{
  expect(()=>validateProvider(pins,"other")).toThrow("Wrong game");
  expect(()=>validateProvider(loader,game)).toThrow("Different NeoForge");
  expect(()=>validateProvider(universal,game)).toThrow("Different NeoForge");
  const root=mkdtempSync(join(tmpdir(),"serverpatch-"));
  try {
    await Bun.write(join(root,"installer.jar"),"unverified");
    await expect(verifyServerPatch(root,pins,game,()=>[])).rejects.toThrow("Changed server input");
  } finally { rmSync(root,{recursive:true,force:true}); }
});

test("a field proof is specific to its game and runtime suppliers",()=>{
  const dfu="ffc138bc2596c291781b0d5e211ccac51f0f2345f27fc2742f335cedf7e2870d";
  const jdk="ac2ca58dc79698741816ed5db6ce50e489852c7d5d05cffcbfcf5315e029fb80";
  const libs=dfu+"\tdfu\n"+jdk+"\tjdk";
  expect(verifiedGameFields(libs,game)).toHaveLength(1);
  for (const wrong of [dfu,jdk,pins]) expect(verifiedGameFields(wrong,game)).toEqual([]);
  expect(verifiedGameFields(libs,"wrong")).toEqual([]);
});

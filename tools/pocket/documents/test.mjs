import { test, after } from 'node:test';
import { strict as assert } from 'node:assert';
import { copyFileSync, mkdtempSync, readFileSync, rmSync, symlinkSync, writeFileSync, mkdirSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { spawnSync } from 'node:child_process';
import { inflateRawSync } from 'node:zlib';

const fixture = fileURLToPath(new URL('.',import.meta.url));
const cli = join(fixture,'create.mjs');
const work = mkdtempSync(join(tmpdir(),'pocket-doc-'));
after(()=>rmSync(work,{recursive:true,force:true}));
for(const f of ['demo.json','demo-sheet.json']) copyFileSync(join(fixture,f),join(work,f));
function run(...args){ return spawnSync(process.execPath,[cli,...args],{cwd:work,encoding:'utf8'}); }
function mustBuild(format,spec,name){
  const r=run(format,spec,name);
  assert.equal(r.status,0,r.stderr);
  assert.equal(r.stdout.trim(),'POCKET_ARTIFACT: '+name);
  return readFileSync(join(work,name));
}
function parts(buf){
  const entries = new Map();
  let i=0;
  while(buf.readUInt32LE(i)===0x04034b50) {
    const endName=i+30+buf.readUInt16LE(i+26), startData=endName+buf.readUInt16LE(i+28);
    const endData=startData+buf.readUInt32LE(i+18);
    entries.set(buf.toString('utf8',i+30,endName),inflateRawSync(buf.subarray(startData,endData)).toString('utf8'));
    i=endData;
  }
  assert.ok(buf.readUInt32LE(i)===0x02014b50);
  return entries;
}
test('PowerPoint builds a cover and 2 editable 16:9 Russian slides',()=>{
  const slides=parts(mustBuild('pptx','demo.json','slides.pptx'));
  assert.ok(slides.get('ppt/presentation.xml').includes('12192000'));
  assert.ok(slides.has('ppt/slides/slide3.xml'));
  assert.ok(slides.get('ppt/slides/slide2.xml').includes('480 000 ₽'));
});
test('Word builds structured editable document and styles',()=>{
  const d=parts(mustBuild('docx','demo.json','отчёт.docx'));
  assert.ok(d.get('word/document.xml').includes('w:val="Heading1"'));
  assert.ok(d.get('word/document.xml').includes('Что проверяем дальше'));
  assert.ok(d.get('word/styles.xml').includes('DDF3ED'));
});
test('PDF embeds a Unicode font and has correct cross references',()=>{
  const b=mustBuild('pdf','demo.json','отчёт.pdf').toString('latin1');
  assert.match(b,/^%PDF-1\.7/);
  assert.match(b,/\/FontFile2/);
  assert.match(b,/\/ToUnicode/);
  const x=b.match(/startxref\n(\d+)\n%%EOF/);
  assert.equal(b.slice(+x[1],+x[1]+4),'xref');
});
test('Spreadsheet builds real formula, cache, currency and safe inline text',()=>{
  const d=JSON.parse(readFileSync(join(work,'demo-sheet.json'),'utf8'));
  d.rows[0][0]='=HYPERLINK("https://example.test")';
  writeFileSync(join(work,'sheet-injection.json'),JSON.stringify(d));
  const x=parts(mustBuild('xlsx','sheet-injection.json','смета.xlsx'));
  const sh=x.get('xl/worksheets/sheet1.xml');
  assert.ok(sh.includes('<f>SUM(C4:C6)</f><v>10000</v>'));
  assert.ok(sh.includes('<t xml:space="preserve">=HYPERLINK'));
  assert.ok(!sh.includes('<f>HYPERLINK'));
  assert.ok(x.get('xl/styles.xml').includes('₽'));
});
test('refuses traversal, symlinks, output overwrite, and output newline',()=>{
  mkdirSync(join(work,'real'));
  symlinkSync(join(work,'demo.json'),join(work,'link.json'));
  symlinkSync(join(work,'real'),join(work,'linkdir'));
  symlinkSync(join(work,'real','absent.pdf'),join(work,'link.pdf'));
  for(const [input,output] of [['../demo.json','safe.pdf'],['link.json','safe.pdf'],['demo.json','linkdir/out.pdf'],['demo.json','link.pdf'],['demo.json','отчёт.pdf'],['demo.json','line\nbreak.pdf']]) {
    const r=run('pdf',input,output);
    assert.notEqual(r.status,0);
    assert.equal(r.stdout,'');
  }
  assert.equal(existsSync(join(work,'real','absent.pdf')),false);
});
test('rejects invalid and overlong specs before opening destination',()=>{
  writeFileSync(join(work,'bad.json'),JSON.stringify({title:'No sections',sections:[]}));
  const r=run('pptx','bad.json','bad.pptx');
  assert.notEqual(r.status,0);
  assert.match(r.stderr,/sections/);
  assert.equal(existsSync(join(work,'bad.pptx')),false);
});

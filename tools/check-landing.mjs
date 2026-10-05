#!/usr/bin/env node
import assert from 'node:assert/strict';
import {mkdir, readFile, writeFile} from 'node:fs/promises';
import {resolve, join} from 'node:path';
import {pathToFileURL} from 'node:url';

const modulePath = process.env.ECOBOT_PLAYWRIGHT_MODULE;
const {chromium} = await import(modulePath ? pathToFileURL(resolve(modulePath)).href : 'playwright');
const base = (process.env.ECOBOT_LANDING_URL || 'http://127.0.0.1:8080').replace(/\/$/, '') + '/';
const results = resolve(process.env.ECOBOT_LANDING_RESULTS || 'build/landing-checks');
await mkdir(results, {recursive: true});
const browser = await chromium.launch({
  headless: true,
  ...(process.env.ECOBOT_BROWSER ? {executablePath: process.env.ECOBOT_BROWSER} : {}),
  args: ['--no-sandbox']
});
const report = [];
try {
  for (const [name, width, height] of [['desktop',1440,1000],['tablet',768,1024],['mobile',390,844],['small',320,740]]) {
    const page = await browser.newPage({viewport:{width,height}, reducedMotion:'reduce'});
    const errors = [], external = [], refusedPrefetches = [];
    page.on('pageerror', error => errors.push(error.message));
    page.on('request', request => { if (!request.url().startsWith(base)) external.push(request.url()); });
    page.on('response', response => {
      if (response.status() < 400) return;
      // Cloudflare Speed Brain refuses speculative fetches for downloads.
      // Only that explicit response is informational; real failures still fail.
      const purpose = response.request().headers()['sec-purpose'] || '';
      if (response.status() === 503 && purpose.includes('prefetch') && response.headers()['cf-speculation-refused']) {
        refusedPrefetches.push(response.url());
      } else errors.push(`${response.status()} ${response.url()}`);
    });
    await page.goto(base, {waitUntil:'networkidle'});
    assert.equal(await page.locator('h1').count(), 1);
    assert.equal(await page.title(), 'ECOBOT-3 — Le idee prendono movimento.');
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, `${name}: overflow`);
    await page.getByRole('tab',{name:'I circuiti',exact:true}).click();
    assert.match(await page.getByRole('tabpanel').innerText(), /driver controlla i motori/);
    await page.keyboard.press('ArrowRight');
    assert.equal(await page.getByRole('tab',{name:'Il codice',exact:true}).getAttribute('aria-selected'), 'true');
    await page.keyboard.press('Home');
    assert.equal(await page.getByRole('tab',{name:'L’insieme',exact:true}).getAttribute('aria-selected'), 'true');
    const menu = page.getByRole('button',{name:/Menu/});
    if (await menu.isVisible()) {
      await menu.click();
      assert.equal(await menu.getAttribute('aria-expanded'), 'true');
      await page.keyboard.press('Escape');
      assert.equal(await menu.getAttribute('aria-expanded'), 'false');
      assert.equal(await menu.evaluate(el => el === document.activeElement), true);
      await menu.click();
      await page.getByRole('navigation').getByRole('link',{name:'Firmware',exact:true}).click();
      assert.equal(await menu.getAttribute('aria-expanded'), 'false');
      assert.equal(await page.locator('#firmware').evaluate(el => el.getBoundingClientRect().top >= 70), true);
    }
    await page.locator('summary').filter({hasText:'Serve una connessione Internet?'}).click();
    assert.equal(await page.locator('details[open]').count(), 1);
    await page.locator('details[open] summary').click();
    await page.evaluate(() => scrollTo(0,0));
    await page.screenshot({path:join(results,`${name}.png`),fullPage:true});
    if (name === 'desktop') await page.screenshot({path:join(results,'desktop-hero.png')});

    for (const path of ['index.html','guida.html','flash.html','privacy.html','condizioni.html']) {
      await page.goto(base + path, {waitUntil:'networkidle'});
      if (path === 'flash.html') {
        assert.equal(await page.title(), 'Flash USB e primo avvio — ECOBOT-3');
        assert.equal(await page.getByRole('heading',{name:/Flash USB/}).count(), 1);
        assert.match(await page.locator('main').innerText(), /No, installa via USB/);
      }
      if (path === 'condizioni.html') {
        assert.equal(await page.title(), 'Condizioni d’uso — ECOBOT-3');
        assert.match(await page.locator('main').innerText(), /Uso responsabile/);
      }
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, `${name}/${path}: overflow`);
      assert.deepEqual(await page.locator('img').evaluateAll(images => images.filter(img => !img.complete || !img.naturalWidth).map(img => img.src)), []);
      const targets = await page.locator('a[href]').evaluateAll(links => links.map(a => a.href));
      for (const target of new Set(targets)) {
        if (!target.startsWith(base)) continue;
        const url = new URL(target);
        const response = await page.request.get(target);
        assert.equal(response.status(), 200, target);
        if (url.hash) {
          const source = await response.text();
          assert(source.includes(`id="${decodeURIComponent(url.hash.slice(1))}"`), `Ancora assente: ${target}`);
        }
      }
    }
    await page.goto(base + 'guida.html');
    const download = page.waitForEvent('download');
    await page.getByRole('link',{name:/Guida tecnica firmware e app/}).click();
    const downloaded = await download;
    assert.equal(downloaded.suggestedFilename(), 'guida-tecnica.md');
    assert.equal(await downloaded.failure(), null);
    assert.deepEqual(await readFile(await downloaded.path()), await readFile(new URL('../landing/risorse/guida-tecnica.md', import.meta.url)), 'Guida scaricata diversa dalla sorgente');
    assert.deepEqual(errors, [], `${name}: browser errors`);
    assert.deepEqual(external, [], `${name}: richieste esterne senza clic`);
    report.push({viewport:name,width,height,result:'passed',refusedPrefetches});
    await page.close();
  }
  const fallback = await browser.newPage({javaScriptEnabled:false,viewport:{width:390,height:844}});
  await fallback.goto(base);
  assert.equal(await fallback.getByRole('navigation').getByRole('link',{name:'Firmware',exact:true}).isVisible(),true);
  assert.equal(await fallback.getByRole('heading',{name:/Le idee/}).isVisible(),true);
  await fallback.locator('summary').first().click();
  assert.equal(await fallback.locator('details[open]').count(),1);
  assert.equal(await fallback.evaluate(() => document.documentElement.scrollWidth <= innerWidth),true);
  await fallback.close();
  report.push({scenario:'no-javascript',result:'passed'});
  await writeFile(join(results,'report.json'),JSON.stringify({at:new Date().toISOString(),base,checks:report},null,2)+'\n');
  console.log('Landing verificata: 4 viewport, menu, tastiera, illustrazione, FAQ, link, download, nessuna richiesta esterna, fallback senza JavaScript.');
} finally {
  await browser.close();
}

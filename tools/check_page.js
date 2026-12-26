// Uses the web page the way a person would, in a real browser.   node tools/check_page.js   (needs playwright)
const { chromium } = require("playwright"),
  http = require("http"),
  fs = require("fs"),
  path = require("path");
const root = path.join(__dirname, "../web"),
  server = http.createServer((q, r) => {
    const f = path.join(root, q.url === "/" ? "index.html" : q.url.split("?")[0]);
    fs.readFile(f, (e, d) => {
      r.writeHead(e ? 404 : 200, { "content-type": f.endsWith(".js") ? "text/javascript" : "text/html" });
      r.end(d);
    });
  });
let bad = 0;
const check = (what, ok, got) => {
  if (!ok) bad++;
  console.log(`${ok ? "ok  " : "FAIL"} ${what}${ok ? "" : ": " + got}`);
};
server.listen(0, "127.0.0.1", async () => {
  const url = `http://127.0.0.1:${server.address().port}/`,
    b = await chromium.launch(),
    errors = [];
  const open = async (o) => {
    const c = await b.newContext({ timezoneId: "America/Los_Angeles", locale: "en-US", ...o }),
      p = await c.newPage();
    p.on("pageerror", (e) => errors.push(e.message));
    await p.clock.install({ time: new Date("2027-04-18T18:40:00-07:00") });
    await p.goto(url);
    await p.waitForTimeout(300);
    return p;
  };
  const text = (p, id) => p.locator("#" + id).textContent();

  const p = await open({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });
  check(
    "sunrise and sunset",
    (await text(p, "rise")) === "6:26 AM" && (await text(p, "set")) === "8:00 PM",
    `${await text(p, "rise")} ${await text(p, "set")}`,
  );
  check(
    "the dial says what it shows",
    /sunset in 1h 20m/.test(await p.locator("#dial").getAttribute("aria-label")),
    await p.locator("#dial").getAttribute("aria-label"),
  );
  check(
    "no sideways scroll on a phone",
    await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    "overflow",
  );

  // Drag the sun from where it is (hour angle for 17:27 solar) down to the bottom: solar midnight
  const at = (th) =>
    p.evaluate((th) => {
      const c = document.getElementById("dial"),
        b = c.getBoundingClientRect(),
        W = b.width,
        H = b.height,
        R = Math.max(40, Math.min(W, H) / 2 - Math.max(26, Math.min(W, H) * 0.075));
      return [b.left + W / 2 + R * Math.sin(th), b.top + H / 2 - R * Math.cos(th)];
    }, th);
  const from = ((17.45 - 12) / 12) * Math.PI,
    cdp = await p.context().newCDPSession(p),
    touch = async (type, th) => {
      const [x, y] = th == null ? [] : await at(th);
      await cdp.send("Input.dispatchTouchEvent", { type, touchPoints: th == null ? [] : [{ x, y }] });
    };
  await touch("touchStart", from);
  for (let k = 1; k <= 12; k++) await touch("touchMove", from + ((Math.PI - from) * k) / 12);
  await touch("touchEnd");
  const label = await p.locator("#dial").getAttribute("aria-label"),
    solar = label.match(/Solar time (\d+):(\d+)/),
    min = (+solar[1] * 60 + +solar[2] + 720) % 1440;
  check("dragging the sun to the bottom gives solar midnight", Math.abs(min - 720) < 8, label);
  check(
    "the page did not scroll while dragging",
    (await p.evaluate(() => scrollY)) === 0,
    await p.evaluate(() => scrollY),
  );
  check("a way back is offered", /back to now/.test(await text(p, "back")), await text(p, "back"));
  await p.tap("#back");
  check(
    "back to now",
    /^17:2|Solar time 17:2/.test(await p.locator("#dial").getAttribute("aria-label")),
    await p.locator("#dial").getAttribute("aria-label"),
  );

  // Touch the year chart at midsummer
  await p.locator("#year").scrollIntoViewIfNeeded();
  const y = await p.locator("#year").boundingBox();
  await p.touchscreen.tap(y.x + 26 + ((y.width - 28) * 171.5) / 365, y.y + 8 + (y.height - 32) * 0.5);
  check(
    "touching the year chart picks June 21 at noon",
    /^Jun 21, 2027, 12:0\d PM\. Sun 6\d° up\. Daylight 5:34 AM to 8:57 PM, 15h 2\dm/.test(await text(p, "read")),
    await text(p, "read"),
  );
  check("the table follows", (await text(p, "dayname")).includes("June 21"), await text(p, "dayname"));
  await p.locator("#year").focus();
  await p.keyboard.press("ArrowRight");
  check("arrow keys move a day", /^Jun 22/.test(await text(p, "read")), await text(p, "read"));
  await p.fill("#pick", "2026-12-25");
  await p.locator("#pick").dispatchEvent("change");
  check("pick a date", /7:44 AM to 4:43 PM/.test(await text(p, "rows")), await text(p, "rows"));

  // Another place, with its own clock
  await p.selectOption("#city", { label: "Tromsø" });
  await p.fill("#pick", "2027-06-21");
  await p.locator("#pick").dispatchEvent("change");
  check("midnight sun in Tromsø", /up all day.*never fully dark/s.test(await text(p, "rows")), await text(p, "rows"));
  await p.reload();
  await p.waitForTimeout(200);
  check("the place is remembered", (await text(p, "where")) === "Tromsø", await text(p, "where"));
  await p.fill("#ilat", "95");
  await p.click("text=Save place");
  check("bad coordinates are refused", /Latitude/.test(await text(p, "said")), await text(p, "said"));
  await p.close();

  // Time-lapses, with the real clock
  const q = await (
    await b.newContext({ viewport: { width: 1280, height: 800 }, timezoneId: "America/Los_Angeles", locale: "en-US" })
  ).newPage();
  q.on("pageerror", (e) => errors.push(e.message));
  await q.goto(url);
  await q.waitForTimeout(300);
  await q.click("#pyear");
  await q.waitForTimeout(2000);
  const r = await text(q, "back");
  const days = (new Date(r.split(",").slice(0, 2).join()) - new Date()) / 864e5;
  check("a year plays about ten days a second", days > 12 && days < 24, `${days} days after 2 s (${r})`);
  await q.click("#pyear");
  check("and stops", await q.locator("#back").isHidden(), "still running");
  await q.click("#pday");
  await q.waitForTimeout(1000);
  check("a day plays", !(await q.locator("#back").isHidden()), "not running");
  await b.close();
  server.close();
  check("no errors in the page", errors.length === 0, errors.join(" | "));
  process.exit(bad ? 1 : 0);
});

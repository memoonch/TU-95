import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';

const routes = new Map([
  ['/', ['preview.html', 'text/html; charset=utf-8']],
  ['/remaster', ['preview.html', 'text/html; charset=utf-8']],
  ['/aircraft', ['preview.html', 'text/html; charset=utf-8']],
  ['/native-960', ['preview.html', 'text/html; charset=utf-8']],
  ['/original-hud', ['preview.html', 'text/html; charset=utf-8']],
  ['/title-background.png', ['assets/title/original-menu-hd.png', 'image/png']],
  ['/TU-95-original-hud-960x540.swf', ['reference/TU-95-original-hud-960x540.swf', 'application/x-shockwave-flash']],
  ['/roll', ['preview.html', 'text/html; charset=utf-8']],
  ['/tumble', ['preview.html', 'text/html; charset=utf-8']],
  ['/tumble-review.swf', ['reference/tumble-review.swf', 'application/x-shockwave-flash']],
  ['/alternate-poses', ['preview.html', 'text/html; charset=utf-8']],
  ['/touchdown', ['preview.html', 'text/html; charset=utf-8']],
  ['/roll-first-hd', ['preview.html', 'text/html; charset=utf-8']],
  ['/first-hd-roll-review.swf', ['reference/first-hd-roll-review.swf', 'application/x-shockwave-flash']],
  ['/roll-generated', ['preview.html', 'text/html; charset=utf-8']],
  ['/effects', ['preview.html', 'text/html; charset=utf-8']],
  ['/refueling', ['preview.html', 'text/html; charset=utf-8']],
  ['/storm', ['preview.html', 'text/html; charset=utf-8']],
  ['/countermeasures', ['preview.html', 'text/html; charset=utf-8']],
  ['/paratroopers', ['preview.html', 'text/html; charset=utf-8']],
  ['/target-airfield', ['preview.html', 'text/html; charset=utf-8']],
  ['/campaign-ending', ['preview.html', 'text/html; charset=utf-8']],
  ['/game.swf', ['reference/game.swf', 'application/x-shockwave-flash']],
  ['/title-remaster.swf', ['reference/title-remaster.swf', 'application/x-shockwave-flash']],
  ['/vector-aircraft.swf', ['reference/vector-aircraft.swf', 'application/x-shockwave-flash']],
  ['/TU-95-960x540.swf', ['reference/TU-95-960x540.swf', 'application/x-shockwave-flash']],
  ['/roll-review.swf', ['reference/roll-review.swf', 'application/x-shockwave-flash']],
  ['/alternate-review.swf', ['reference/alternate-review.swf', 'application/x-shockwave-flash']],
  ['/touchdown-review.swf', ['reference/touchdown-review.swf', 'application/x-shockwave-flash']],
  ['/generated-roll-review.swf', ['reference/generated-roll-review.swf', 'application/x-shockwave-flash']],
  ['/effects-review.swf', ['reference/effects-review.swf', 'application/x-shockwave-flash']],
  ['/refueling-review.swf', ['reference/refueling-review.swf', 'application/x-shockwave-flash']],
  ['/storm-review.swf', ['reference/storm-review.swf', 'application/x-shockwave-flash']],
  ['/countermeasures-review.swf', ['reference/countermeasures-review.swf', 'application/x-shockwave-flash']],
  ['/paratroopers-review.swf', ['reference/paratroopers-review.swf', 'application/x-shockwave-flash']],
  ['/target-airfield-review.swf', ['reference/target-airfield-review.swf', 'application/x-shockwave-flash']],
  ['/campaign-review.swf', ['reference/campaign-review.swf', 'application/x-shockwave-flash']],
]);

const server = createServer(async (request, response) => {
  const asset = routes.get(request.url);
  if (!asset) {
    response.writeHead(404).end('Page not found.');
    return;
  }

  const [file, contentType] = asset;
  try {
    const body = await readFile(new URL(file, import.meta.url));
    response.writeHead(200, { 'Content-Type': contentType, 'Content-Length': body.length }).end(body);
  } catch (error) {
    const missing = error.code === 'ENOENT';
    response.writeHead(missing ? 404 : 500, { 'Content-Type': 'text/plain' });
    response.end(missing ? `Missing ${file}.` : `Could not read ${file}.`);
  }
});

const port = Number(process.env.TU95_PREVIEW_PORT ?? 8765);
server.listen(port, '127.0.0.1', () => {
  console.log(`TU-95 reference preview at http://127.0.0.1:${port}/`);
});

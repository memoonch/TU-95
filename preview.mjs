import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';

const routes = new Map([
  ['/', ['preview.html', 'text/html; charset=utf-8']],
  ['/remaster', ['preview.html', 'text/html; charset=utf-8']],
  ['/aircraft', ['preview.html', 'text/html; charset=utf-8']],
  ['/roll', ['preview.html', 'text/html; charset=utf-8']],
  ['/roll-generated', ['preview.html', 'text/html; charset=utf-8']],
  ['/game.swf', ['reference/game.swf', 'application/x-shockwave-flash']],
  ['/title-remaster.swf', ['reference/title-remaster.swf', 'application/x-shockwave-flash']],
  ['/vector-aircraft.swf', ['reference/vector-aircraft.swf', 'application/x-shockwave-flash']],
  ['/roll-review.swf', ['reference/roll-review.swf', 'application/x-shockwave-flash']],
  ['/generated-roll-review.swf', ['reference/generated-roll-review.swf', 'application/x-shockwave-flash']],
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
    response.writeHead(200, { 'Content-Type': contentType }).end(body);
  } catch (error) {
    const missing = error.code === 'ENOENT';
    response.writeHead(missing ? 404 : 500, { 'Content-Type': 'text/plain' });
    response.end(missing ? `Missing ${file}.` : `Could not read ${file}.`);
  }
});

server.listen(8765, '127.0.0.1', () => {
  console.log('TU-95 reference preview: http://127.0.0.1:8765/');
});

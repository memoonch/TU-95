import { readFile, writeFile } from 'node:fs/promises';
import { deflateSync, inflateSync } from 'node:zlib';

const [source, output] = process.argv.slice(2);
if (!source || !output || source === output) {
  throw new Error('Usage: node polish-transitions.mjs <source.swf> <output.swf>');
}

const swf = await readFile(source);
if (swf.toString('ascii', 0, 3) !== 'CWS') {
  throw new Error('Expected a zlib-compressed TU-95 SWF.');
}

const movie = inflateSync(swf.subarray(8));
const rectLength = (firstByte) => Math.ceil((5 + 4 * (firstByte >> 3)) / 8);
let offset = rectLength(movie[0]) + 4;
const parts = [movie.subarray(0, offset)];
const edits = new Set();

function tag(code, body) {
  const header = Buffer.alloc(6);
  header.writeUInt16LE((code << 6) | 63, 0);
  header.writeUInt32LE(body.length, 2);
  return Buffer.concat([header, body]);
}

while (offset < movie.length) {
  const start = offset;
  const header = movie.readUInt16LE(offset);
  const code = header >> 6;
  let size = header & 63;
  offset += 2;
  if (size === 63) {
    size = movie.readUInt32LE(offset);
    offset += 4;
  }
  const body = movie.subarray(offset, offset + size);
  offset += size;
  const id = size >= 2 ? body.readUInt16LE() : null;

  if ((code === 20 || code === 36) && id === 213) {
    // This bitmap only draws the dithered frame. Keep its ID and dimensions.
    const frame = Buffer.alloc(7);
    frame.writeUInt16LE(213, 0);
    frame[2] = 5;
    frame.writeUInt16LE(670, 3);
    frame.writeUInt16LE(450, 5);
    const transparentPixels = deflateSync(Buffer.alloc(670 * 450 * 4));
    parts.push(tag(36, Buffer.concat([frame, transparentPixels])));
    edits.add('frame');
  } else if (code === 9 && body.equals(Buffer.from([0, 0, 0]))) {
    // The preloader and any empty frames use this stage color.
    parts.push(tag(9, Buffer.from([18, 33, 48])));
    edits.add('stage color');
  } else {
    parts.push(movie.subarray(start, offset));
  }
}

if (edits.size !== 2) {
  throw new Error(`Expected two visual edits, found ${[...edits].join(', ')}.`);
}

const patched = Buffer.concat(parts);
const header = Buffer.from(swf.subarray(0, 8));
header.writeUInt32LE(patched.length + 8, 4);
await writeFile(output, Buffer.concat([header, deflateSync(patched)]));

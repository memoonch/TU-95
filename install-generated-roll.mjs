import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { deflateSync, inflateSync } from 'node:zlib';

function* tags(data, offset) {
  while (offset < data.length) {
    const start = offset;
    const header = data.readUInt16LE(offset);
    offset += 2;
    let length = header & 63;
    if (length === 63) {
      length = data.readUInt32LE(offset);
      offset += 4;
    }
    const body = data.subarray(offset, offset + length);
    offset += length;
    yield { code: header >> 6, body, raw: data.subarray(start, offset) };
  }
}

function tag(code, body) {
  const header = Buffer.alloc(6);
  header.writeUInt16LE((code << 6) | 63);
  header.writeUInt32LE(body.length, 2);
  return Buffer.concat([header, body]);
}

function readMovie(file) {
  assert.equal(file.toString('ascii', 0, 3), 'CWS');
  const data = inflateSync(file.subarray(8));
  const offset = Math.ceil((5 + 4 * (data[0] >> 3)) / 8) + 4;
  return { data, offset };
}

const gameFile = await readFile('reference/vector-aircraft.swf');
const previewFile = await readFile('reference/generated-roll-review.swf');
const game = readMovie(gameFile);
const preview = readMovie(previewFile);
const art = [...tags(preview.data, preview.offset)];
const bitmaps = art.filter(t => t.code === 36 && t.body.readUInt16LE() >= 1 && t.body.readUInt16LE() <= 16);
const shapes = art.filter(t => t.code === 32 && t.body.readUInt16LE() >= 100 && t.body.readUInt16LE() < 116);
assert.equal(bitmaps.length, 16);
assert.equal(shapes.length, 16);
const timeline = art.filter(t => t.code === 1 || t.code === 26);
const frames = [];
let pose = 0;
for (const t of timeline) {
  if (t.code === 26) pose = t.body.readUInt16LE(3) - 100;
  if (t.code === 1) frames.push(pose);
}
assert.equal(frames.length, 74);

const output = [game.data.subarray(0, game.offset)];
let count = 0;
for (const record of tags(game.data, game.offset)) {
  const id = record.body.length >= 2 ? record.body.readUInt16LE() : -1;
  if (record.code === 2 && id >= 285 && id <= 429 && id % 2 === 1) {
    const index = (id - 285) / 2;
    const frame = Math.round(index * (frames.length - 1) / 72);
    const selected = frames[frame];
    const bitmap = Buffer.from(bitmaps[selected].body);
    bitmap.writeUInt16LE(2400 + index);
    const shape = Buffer.from(shapes[selected].body);
    shape.writeUInt16LE(id);
    const rectLength = Math.ceil((5 + 4 * (shape[2] >> 3)) / 8);
    const fill = 2 + rectLength;
    assert.equal(shape[fill], 1);
    shape.writeUInt16LE(2400 + index, fill + 2);
    output.push(tag(36, bitmap), tag(32, shape));
    count++;
  } else {
    output.push(record.raw);
  }
}
assert.equal(count, 73);
const data = Buffer.concat(output);
const header = Buffer.from(gameFile.subarray(0, 8));
header.writeUInt32LE(data.length + 8, 4);
await writeFile('reference/vector-aircraft.swf', Buffer.concat([header, deflateSync(data)]));
console.log(`Installed generated artwork into ${count} roll shapes.`);

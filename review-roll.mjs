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

const originalHud = process.argv.slice(2).includes('original-hud');
const source = await readFile(new URL(originalHud ? 'reference/TU-95-original-hud-960x540.swf' : 'reference/vector-aircraft.swf', import.meta.url));
const alternate = process.argv.slice(2).includes('alternate');
const tumble = process.argv.slice(2).includes('tumble');
assert.equal(source.toString('ascii', 0, 3), 'CWS');
const movie = inflateSync(source.subarray(8));
const rateOffset = Math.ceil((5 + 4 * (movie[0] >> 3)) / 8);
const definitions = [];
const bitmaps = new Map();
const includedBitmaps = new Set();
let shapeCount = 0;
let roll;
for (const tag of tags(movie, rateOffset + 4)) {
  if (![2, 32, 35, 36, 39].includes(tag.code)) continue;
  const id = tag.body.readUInt16LE();
  if (originalHud && [35, 36].includes(tag.code)) bitmaps.set(id, tag);
  if (alternate && !originalHud) {
    if ((tag.code === 36 && id >= 2911 && id <= 2920)
        || (tag.code === 2 && id >= 763 && id <= 781 && id % 2 === 1)) definitions.push(tag.raw);
    if (tag.code === 39 && id === 782) roll = tag.body;
    continue;
  }
  if (!originalHud && !alternate && ((tag.code === 35 && id >= 2100 && id <= 2172) ||
      (tag.code === 36 && id >= 2400 && id <= 2472))) definitions.push(tag.raw);
  const [firstShape, lastShape] = tumble ? [704, 760] : alternate ? [763, 781] : [285, 429];
  if ((tag.code === 2 || tag.code === 32) && id >= firstShape && id <= lastShape && id % 2 === firstShape % 2) {
    if (originalHud) {
      const fill = 2 + Math.ceil((5 + 4 * (tag.body[2] >> 3)) / 8);
      const bitmap = bitmaps.get(tag.body.readUInt16LE(fill + 2));
      assert(bitmap, `missing bitmap for shape ${id}`);
      if (!includedBitmaps.has(bitmap)) {
        definitions.push(bitmap.raw);
        includedBitmaps.add(bitmap);
      }
    }
    definitions.push(tag.raw);
    shapeCount++;
  }
  if (tag.code === 39 && id === (tumble ? 761 : alternate ? 782 : 430)) roll = tag.body;
}
assert(originalHud ? shapeCount === (tumble ? 29 : alternate ? 10 : 73)
  : tumble ? definitions.length === 58 : alternate ? definitions.length === 20 : definitions.length >= 146);
assert(roll);
const timeline = [...tags(roll, 4)];
const displayFrames = roll.readUInt16LE(2) - 1;
const visibleTimeline = [];
let frames = 0;
for (const record of timeline) {
  if ([1, 26, 28].includes(record.code)) visibleTimeline.push(record.raw);
  if (record.code === 1 && ++frames === displayFrames) break;
}
assert.equal(frames, displayFrames);

// Use the original sprite coordinates on a 250 × 200 stage.
const bits = [14, 0, 5000, 0, 4000]
  .map((value, index) => value.toString(2).padStart(index === 0 ? 5 : 14, '0')).join('');
const rect = Buffer.from(bits.padEnd(Math.ceil(bits.length / 8) * 8, '0')
  .match(/.{8}/g).map((byte) => Number.parseInt(byte, 2)));
const frameCount = Buffer.alloc(2);
frameCount.writeUInt16LE(displayFrames);
const stage = Buffer.concat([rect, movie.subarray(rateOffset, rateOffset + 2), frameCount]);
const blueBackground = Buffer.from([0x43, 0x02, 0x26, 0x3c, 0x50]);
const data = Buffer.concat([stage, blueBackground, ...definitions, ...visibleTimeline, Buffer.alloc(2)]);
const header = Buffer.from(source.subarray(0, 8));
header.writeUInt32LE(data.length + 8, 4);
await writeFile(new URL(tumble ? 'reference/tumble-review.swf' : alternate ? 'reference/alternate-review.swf' : 'reference/roll-review.swf', import.meta.url),
  Buffer.concat([header, deflateSync(data)]));

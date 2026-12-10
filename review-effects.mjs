import { readFile, writeFile } from 'node:fs/promises';
import { deflateSync, inflateSync } from 'node:zlib';

const sourcePath = process.argv.includes('--original-hud')
  ? './reference/original-with-hud.swf' : './reference/vector-aircraft.swf';
const source = await readFile(new URL(sourcePath, import.meta.url));
const refueling = process.argv[2] === 'refueling';
const storm = process.argv[2] === 'storm';
const countermeasures = process.argv[2] === 'countermeasures';
const paratroopers = process.argv[2] === 'paratroopers';
const targetAirfield = process.argv[2] === 'target-airfield';
const touchdown = process.argv[2] === 'touchdown';
if (source.toString('ascii', 0, 3) !== 'CWS') throw new Error('Expected a compressed game SWF');
const movie = inflateSync(source.subarray(8));
const rectSize = Math.ceil((5 + 4 * (movie[0] >> 3)) / 8);
const stage = Buffer.from(movie.subarray(0, rectSize + 4));
const frameCount = targetAirfield ? 270 : refueling || countermeasures || paratroopers || touchdown ? 144 : 96;
stage.writeUInt16LE(frameCount, rectSize + 2);

// Copy assets from the game and build a new root timeline without mission scripts.
const definitions = new Set([2, 6, 8, 10, 11, 14, 20, 21, 22, 32, 33, 35, 36, 37, 39,
  46, 48, 60, 75, 83, 84, 87, 90]);
const assets = [];
const required = new Set(storm ? [1066, 1069, 1073, 1076] : refueling ? [673, 678, 1057]
  : countermeasures ? [2881, 151, 266, 964, 1080]
    : paratroopers ? [110, 1085, 1088, 1090]
      : targetAirfield ? [270, 1107, 2893] : touchdown ? [101, 244, 539, 699, 761, 782] : [77, 95, 101, 127, 266]);
for (let offset = stage.length; offset < movie.length;) {
  const start = offset;
  const header = movie.readUInt16LE(offset);
  offset += 2;
  let length = header & 63;
  if (length === 63) {
    length = movie.readUInt32LE(offset);
    offset += 4;
  }
  const code = header >>> 6;
  if (definitions.has(code)) {
    const id = length >= 2 ? movie.readUInt16LE(offset) : 0;
    // Each sprite's nested art is defined before the sprite itself.
    assets.push(targetAirfield && code === 39 && id === 1107
      ? tag(code, playImpact(movie.subarray(offset, offset + length)))
      : movie.subarray(start, offset + length));
    if (code === 39) required.delete(id);
    if (required.size === 0) break;
  }
  offset += length;
}
if (required.size) throw new Error(`Missing effect clips: ${[...required].join(", ")}`);

function tag(code, body = Buffer.alloc(0)) {
  const header = Buffer.alloc(body.length < 63 ? 2 : 6);
  header.writeUInt16LE((code << 6) | Math.min(body.length, 63));
  if (body.length >= 63) header.writeUInt32LE(body.length, 2);
  return Buffer.concat([header, body]);
}

function playImpact(sprite) {
  const children = [sprite.subarray(0, 4)];
  for (let offset = 4; offset < sprite.length;) {
    const start = offset;
    const header = sprite.readUInt16LE(offset);
    let size = header & 63;
    offset += 2;
    if (size === 63) {
      size = sprite.readUInt32LE(offset);
      offset += 4;
    }
    const code = header >>> 6;
    if (code === 1) {
      children.push(sprite.subarray(start));
      break;
    }
    // The live mission starts this clip when a hit is detected.
    if (code !== 12) children.push(sprite.subarray(start, offset + size));
    offset += size;
  }
  return Buffer.concat(children);
}

function bits(value, width) {
  return (value & ((1 << width) - 1)).toString(2).padStart(width, '0');
}

function place(id, depth, x, y, scale = 1) {
  const prefix = Buffer.alloc(id === null ? 3 : 5);
  prefix[0] = id === null ? 5 : 6;
  prefix.writeUInt16LE(depth, 1);
  if (id !== null) prefix.writeUInt16LE(id, 3);
  const factor = bits(Math.round(scale * 65536), 18);
  let matrix = (scale === 1 ? '0' : '1' + bits(18, 5) + factor + factor)
    + '0' + bits(17, 5) + bits(Math.round(x * 20), 17) + bits(Math.round(y * 20), 17);
  matrix = matrix.padEnd(Math.ceil(matrix.length / 8) * 8, '0');
  return tag(26, Buffer.concat([prefix, Buffer.from(matrix.match(/.{8}/g).map(byte => parseInt(byte, 2)))]));
}

function remove(depth) {
  const data = Buffer.alloc(2);
  data.writeUInt16LE(depth);
  return tag(28, data);
}

const timeline = [tag(9, Buffer.from(targetAirfield ? [120, 142, 140] : paratroopers ? [105, 130, 116]
  : refueling ? [157, 175, 182] : [137, 154, 162]))];
for (let frame = 0; frame < frameCount; frame++) {
  if (touchdown) {
    if (frame === 0) {
      timeline.push(place(539, 2, -120, 108), place(761, 20, 220, 216),
        place(244, 21, 344, 330), place(244, 22, 394, 330));
    }
    if (frame === 6 || frame === 76) {
      timeline.push(remove(21), remove(22));
    }
    if (frame === 29) timeline.push(remove(20), place(699, 20, 267, 327));
    if (frame === 70) {
      timeline.push(remove(20), place(782, 20, 220, 244),
        place(244, 21, 344, 330), place(244, 22, 394, 330));
    }
    if (frame === 100) timeline.push(remove(20), place(699, 20, 267, 327));
    if ((frame >= 6 && frame <= 34 || frame >= 76 && frame <= 104) && frame % 4 === 2) {
      timeline.push(place(101, 40 + frame, 357, 321, .43));
    }
    timeline.push(tag(1));
    continue;
  }
  if (targetAirfield) {
    if (frame === 0) timeline.push(place(2893, 10, 28, 173));
    if (frame === 16) timeline.push(place(270, 20, 162, 146));
    if (frame === 40) timeline.push(remove(20), place(1107, 30, 0, -10));
    timeline.push(tag(1));
    continue;
  }
  if (paratroopers) {
    if (frame === 0) {
      timeline.push(place(1085, 10, 335, 290), place(1088, 11, 335, 170));
    }
    for (let slot = 0; slot < 3; slot++) {
      const age = frame - slot * 18;
      if (age >= 0 && age < 92) {
        const y = 75 + 4 * Math.min(age, 14) + 1.65 * Math.max(0, age - 14);
        timeline.push(place(age === 0 ? 110 : null, 20 + slot, 289 + slot * 42 + age * .2, y, 1.3));
      }
      if (age === 92) {
        timeline.push(remove(20 + slot), place(103, 30 + slot, 307 + slot * 42, 258, 1.3));
      }
    }
    timeline.push(tag(1));
    continue;
  }
  if (countermeasures) {
    if (frame === 0) timeline.push(place(964, 10, 205, 175), place(1080, 11, 165, 286));
    if (frame < 66) {
      // The missile clip's internal placement faces left.
      const x = 530 - frame * 7;
      timeline.push(place(frame === 0 ? 151 : null, 20, x, 151, 2.45));
      if (frame % 2 === 0) {
        timeline.push(place(2881, 100 + frame / 2, x + 44, 154, .42));
      }
    }
    if (frame === 66) timeline.push(remove(20));
    if (frame === 4 || frame === 45) {
      if (frame === 45) timeline.push(remove(80));
      timeline.push(place(266, 80, 392, 300, 1.55));
    }
    if (frame === 92) timeline.push(remove(80));
    timeline.push(tag(1));
    continue;
  }
  if (storm) {
    if (frame === 0) {
      timeline.push(place(85, 1, 335, 1135));
      timeline.push(place(2490, 2, 335, 316), place(543, 3, 848, 328), place(550, 4, 1170, 328));
      timeline.push(place(1069, 10, 335, 430));
      timeline.push(place(1073, 20, 505, 189, 1.1));
    }
    timeline.push(place(frame === 0 ? 1066 : null, 8, -300 + frame * 2, 104));
    timeline.push(place(frame === 0 ? 1076 : null, 9, 575 - frame * 2, 316));
    timeline.push(tag(1));
    continue;
  }
  if (refueling) {
    if (frame === 0) timeline.push(place(1057, 10, 421, 254, 1.8), place(673, 20, 178, 220, 1.8));
    if (frame === 42) {
      timeline.push(remove(20), place(678, 20, 178, 220, 1.8));
    }
    if (frame === 136) timeline.push(remove(10), remove(20));
    timeline.push(tag(1));
    continue;
  }
  if (frame < 60 && frame % 6 === 0) {
    const slot = frame / 6;
    timeline.push(place(77, 10 + slot, 104, 91));
    timeline.push(place(95, 25 + slot, 312, 91, 0.75));
    timeline.push(place(101, 40 + slot, 555, 173, 0.75));
  }
  if (frame >= 5 && frame <= 60 && (frame - 5) % 18 === 0) {
    if (frame > 5) timeline.push(remove(70));
    timeline.push(place(266, 70, 202, 294, 1.45));
  }
  if (frame === 5) {
    timeline.push(place(127, 80, 419, 236, 0.38));
  }
  if (frame === 87) {
    for (const depth of [10, 25, 40]) {
      for (let slot = 0; slot < 10; slot++) timeline.push(remove(depth + slot));
    }
    timeline.push(remove(70), remove(80));
  }
  timeline.push(tag(1));
}
timeline.push(tag(0));
const body = Buffer.concat([stage, ...assets, ...timeline]);
const header = Buffer.from(source.subarray(0, 8));
header.writeUInt32LE(body.length + 8, 4);
const output = storm ? './reference/storm-review.swf'
  : refueling ? './reference/refueling-review.swf'
  : countermeasures ? './reference/countermeasures-review.swf'
    : paratroopers ? './reference/paratroopers-review.swf'
      : targetAirfield ? './reference/target-airfield-review.swf'
        : touchdown ? './reference/touchdown-review.swf' : './reference/effects-review.swf';
await writeFile(new URL(output, import.meta.url),
  Buffer.concat([header, deflateSync(body)]));


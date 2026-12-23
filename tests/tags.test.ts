import assert from "node:assert/strict";
import { test } from "node:test";
import { fileName, readId3 } from "../app/lib/tags.ts";

test("names a music file", () => {
  assert.deepEqual(fileName("03 - Sabin Rai - Samarpan.mp3"), { title: "Samarpan", artist: "Sabin Rai" });
  assert.deepEqual(fileName("my_song.m4a"), { title: "my song", artist: "" });
});

test("reads the title and artist in an MP3", () => {
  const frame = (id: string, encoding: number, text: Buffer) => {
    const size = Buffer.alloc(4);
    size.writeUInt32BE(text.length + 1);
    return Buffer.concat([Buffer.from(id), size, Buffer.from([0, 0, encoding]), text]);
  };
  const frames = Buffer.concat([frame("TIT2", 1, Buffer.from("\ufeffसमर्पण", "utf16le")), frame("TPE1", 0, Buffer.from("Sabin Rai\0"))]);
  const tag = Buffer.concat([Buffer.from("ID3"), Buffer.from([3, 0, 0, 0, 0, frames.length >> 7, frames.length & 127]), frames]);
  assert.deepEqual(readId3(tag), { title: "समर्पण", artist: "Sabin Rai" });
  // Cut off, damaged or missing tags are no error.
  assert.deepEqual(readId3(tag.subarray(0, 30)), { title: "", artist: "" });
  assert.deepEqual(readId3(Buffer.alloc(100, 255)), { title: "", artist: "" });
});

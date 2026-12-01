import { test } from "node:test";
import assert from "node:assert/strict";
import { parseSearch, SearchGate } from "./src/index.mjs";
const query = (s) => parseSearch(new URL("https://test.example/v1/search?" + s));
test("exact issue preserves edition and issue", () => {
  assert.equal(query("title=Absolute+Batman&subject=series&year=2024&issue=8"), "Absolute Batman 2024 #8 comic");
});
test("broader storyline query", () => {
  assert.equal(query("title=Absolute+Batman&subject=series&mode=broad&related=Batman"), "Batman comic review story breakdown");
});
test("reject invalid or extra inputs", () => {
  for (const q of ["title=Batman&subject=bogus","title=Batman&subject=event&issue=1","title=Batman&subject=series&year=1234","title=Batman&subject=series&url=https%3A%2F%2Fexample.com","title=Batman&title=Other&subject=series","title=Batman%00&subject=series"]) assert.equal(query(q), null);
});

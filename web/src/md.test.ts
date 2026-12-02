import { expect, test } from "vitest";
import privacy from "../../PRIVACY.md?raw";
import terms from "../../TERMS.md?raw";
import credits from "../../THIRD_PARTY.md?raw";

test("policy files carry the key statements", () => {
  expect(privacy).toContain("never receives your data");
  expect(privacy).toContain("Open Food Facts");
  expect(terms).toContain("Not medical advice");
  expect(terms).toContain("14 or older");
  expect(credits).toContain("ZXing");
  expect(credits).toContain("Apache License 2.0");
});
test("links in policies are https", () => {
  for (const m of (privacy + terms + credits).matchAll(/https?:\/\/[^\s)]+/g)) expect(m[0]).toMatch(/^https:/);
});

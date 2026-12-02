import { expect, test } from "vitest";
import { cell, diaryCsv, weightsCsv } from "./csv";
import { makeEntry } from "./model";

test("cells are quoted and formulas defused", () => {
  expect(cell('Rice, "white"')).toBe('"Rice, ""white"""');
  expect(cell("=HYPERLINK(1)")).toBe("'=HYPERLINK(1)");
  expect(cell(-5)).toBe("-5");
  expect(cell(null)).toBe("");
});
test("diary and weights rows", () => {
  const e = makeEntry({ id: 1, date: "2026-12-01", meal: "Lunch", name: "Rice", grams: 100, macros: { kcal: 130, protein: 3, carbs: 28, fat: 0.5 } });
  expect(diaryCsv([e]).split("\r\n")[1]).toBe("2026-12-01,Lunch,Rice,100,130,3,28,0.5");
  expect(weightsCsv([["2026-12-02", 80], ["2026-12-01", 81]])).toBe("date,kg\r\n2026-12-01,81\r\n2026-12-02,80\r\n");
});

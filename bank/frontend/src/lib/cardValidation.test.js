import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  FIELD_ORDER,
  normalizeHolderName,
  toPaymentRequest,
  validateCard,
} from "./cardValidation.js";

const NOW = new Date(Date.UTC(2026, 10, 25));

const VALID = {
  pan: "4111 1111 1111 1111",
  expiry: "12/28",
  securityCode: "123",
  cardHolderName: "Petar Petrović",
};

const check = (changes) => validateCard({ ...VALID, ...changes }, NOW);

describe("validateCard", () => {
  it("accepts correct data", () => {
    assert.deepEqual(validateCard(VALID, NOW), {});
  });

  it("reports every empty field as required", () => {
    const errors = validateCard(
      { pan: "", expiry: "", securityCode: "", cardHolderName: "" },
      NOW,
    );
    assert.deepEqual(errors, {
      pan: "required",
      expiry: "required",
      securityCode: "required",
      cardHolderName: "required",
    });
    assert.deepEqual(Object.keys(errors), FIELD_ORDER);
  });

  describe("card number", () => {
    it("accepts numbers of every accepted brand", () => {
      for (const pan of [
        "4111111111111111",
        "5555555555554444",
        "2221001234567896",
        "9891001234567890",
      ]) {
        assert.deepEqual(check({ pan }), {}, pan);
      }
    });

    it("accepts spaces and dashes", () => {
      assert.deepEqual(check({ pan: "4111-1111-1111-1111" }), {});
    });

    it("rejects the wrong length", () => {
      assert.equal(check({ pan: "411111111111" }).pan, "panLength");
      assert.equal(check({ pan: "41111111111111111" }).pan, "panLength");
      assert.equal(check({ pan: "4111 1111 1111 111a" }).pan, "panLength");
    });

    it("rejects a brand the bank does not accept, even with a correct Luhn digit", () => {
      assert.equal(check({ pan: "3782822463100005" }).pan, "panBrand");
      assert.equal(check({ pan: "6011111111111117" }).pan, "panBrand");
    });

    it("rejects a wrong check digit", () => {
      assert.equal(check({ pan: "4111111111111112" }).pan, "panLuhn");
      assert.equal(check({ pan: "9891001234567891" }).pan, "panLuhn");
    });
  });

  describe("expiry", () => {
    it("accepts the current month: the card is valid to its end", () => {
      assert.deepEqual(check({ expiry: "11/26" }), {});
    });

    it("rejects a month that has passed", () => {
      assert.equal(check({ expiry: "10/26" }).expiry, "expiryPast");
      assert.equal(check({ expiry: "12/25" }).expiry, "expiryPast");
    });

    it("accepts up to ten years ahead and no further", () => {
      assert.deepEqual(check({ expiry: "11/36" }), {});
      assert.equal(check({ expiry: "12/36" }).expiry, "expiryFuture");
      assert.equal(check({ expiry: "01/99" }).expiry, "expiryFuture");
    });

    it("rejects a wrong shape", () => {
      for (const expiry of [
        "1228",
        "1/28",
        "13/28",
        "00/28",
        "12/2028",
        "12-28",
        "ab/cd",
        "12/2",
      ]) {
        assert.equal(check({ expiry }).expiry, "expiryFormat", expiry);
      }
    });

    it("counts months in UTC", () => {
      const lateEvening = new Date(Date.UTC(2026, 10, 30, 23, 30));
      assert.deepEqual(
        validateCard({ ...VALID, expiry: "11/26" }, lateEvening),
        {},
      );
      const nextMonth = new Date(Date.UTC(2026, 11, 1, 0, 30));
      assert.equal(
        validateCard({ ...VALID, expiry: "11/26" }, nextMonth).expiry,
        "expiryPast",
      );
    });
  });

  describe("security code", () => {
    it("needs exactly three digits", () => {
      assert.deepEqual(check({ securityCode: "000" }), {});
      for (const securityCode of ["12", "1234", "abc", "12a"]) {
        assert.equal(
          check({ securityCode }).securityCode,
          "codeFormat",
          securityCode,
        );
      }
    });
  });

  describe("holder name", () => {
    it("accepts names with diacritics and the allowed punctuation", () => {
      for (const cardHolderName of [
        "Petar Petrović",
        "Đorđe Đoković",
        "Milica Ćirić",
        "Ann-Marie O'Neil Jr.",
        "  petar   petrovic  ",
      ]) {
        assert.deepEqual(check({ cardHolderName }), {}, cardHolderName);
      }
    });

    it("rejects names the bank could not print on a card", () => {
      for (const cardHolderName of [
        "A",
        "Petar123",
        "Петар Петровић",
        "A".repeat(27),
        "<b>x</b>",
        "Ana_Anic",
      ]) {
        assert.equal(
          check({ cardHolderName }).cardHolderName,
          "nameFormat",
          cardHolderName,
        );
      }
    });

    it("accepts the longest name", () => {
      assert.deepEqual(check({ cardHolderName: "A".repeat(26) }), {});
    });

    it("treats spaces only as empty", () => {
      assert.equal(check({ cardHolderName: "   " }).cardHolderName, "required");
    });
  });
});

describe("normalizeHolderName", () => {
  it("matches the bank's normalization", () => {
    assert.equal(normalizeHolderName("Petar Petrović"), "PETAR PETROVIC");
    assert.equal(normalizeHolderName("Česlav Šušnjar Žž"), "CESLAV SUSNJAR ZZ");
    assert.equal(normalizeHolderName("Đorđe Đoković"), "DJORDJE DJOKOVIC");
    assert.equal(
      normalizeHolderName("  ana   maria\tkovac "),
      "ANA MARIA KOVAC",
    );
    assert.equal(normalizeHolderName(undefined), "");
  });
});

describe("toPaymentRequest", () => {
  it("sends exactly the four fields in the form the bank expects", () => {
    assert.deepEqual(
      toPaymentRequest({ ...VALID, cardHolderName: "  Petar   Petrović " }),
      {
        pan: "4111111111111111",
        expiry: "12/28",
        securityCode: "123",
        cardHolderName: "Petar Petrović",
      },
    );
  });

  it("does not send anything else", () => {
    const request = toPaymentRequest({ ...VALID, extra: "no" });
    assert.deepEqual(Object.keys(request).sort(), [
      "cardHolderName",
      "expiry",
      "pan",
      "securityCode",
    ]);
  });
});

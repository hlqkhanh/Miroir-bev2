import fs from "node:fs";
import assert from "node:assert/strict";
import { authErrorMessage, authRetryAfterSeconds, rethrowAuthServiceError } from "../../miroir/frontend-java/src/api/authErrors.js";
import { readApiResult, resultRequest } from "../../miroir/frontend-java/src/api/resultContract.js";

const checks = [];
async function check(name, action) {
  await action(); checks.push(name); console.log("PASS", name);
}
const failure = (status, message) => Object.assign(new Error(`Request failed with status code ${status}`), {
  response: { status, data: { success: false, code: status, message, result: null }, headers: {} },
});
for (const status of [400, 401, 403, 404, 422, 429, 500, 503]) {
  await check(status + " preserves the exact backend message", () => {
    assert.equal(authErrorMessage(failure(status, "Actual backend message")), "Actual backend message");
  });
}
await check("429 message is exact; Retry-After is separate", () => {
  const error = failure(429, "Đã vượt hạn mức. Vui lòng thử lại.");
  error.response.headers["retry-after"] = "7";
  assert.equal(authErrorMessage(error), error.response.data.message);
  assert.equal(authRetryAfterSeconds(error), 7);
});
await check("Invalid retry headers do not produce invalid hints", () => {
  for (const value of [undefined, "", "0", "-1", "invalid"]) {
    const error = failure(429, "Limit"); error.response.headers["retry-after"] = value;
    assert.equal(authRetryAfterSeconds(error), 0);
  }
  const unavailable = failure(503, "Unavailable"); unavailable.response.headers["retry-after"] = "1";
  assert.equal(authRetryAfterSeconds(unavailable), 0);
});
await check("HTML/missing-message 503 and 429 use availability fallbacks", () => {
  const error = failure(503, null); error.response.data = "<html>Unavailable</html>";
  assert.match(authErrorMessage(error), /temporarily unavailable/);
  assert.match(authErrorMessage(failure(429, {})), /Too many requests/);
});
await check("Local validation text is preserved", () => {
  assert.equal(authErrorMessage(new Error("Passwords do not match.")), "Passwords do not match.");
});
await check("Envelope message wins over nested result.message", () => {
  const body = { success: false, code: 429, message: "Actual backend quota message", result: { message: "Invalid email or password.", reason: "quota" } };
  const view = readApiResult(body);
  assert.equal(view.message, body.message); assert.equal(view.reason, "quota");
});
await check("Axios error adapter preserves canonical message, status and headers", async () => {
  const error = failure(503, "Actual backend service message");
  error.response.headers["retry-after"] = "1"; error.response.data.result = { message: "Invalid email or password." };
  await assert.rejects(resultRequest(Promise.reject(error)), value => {
    assert.equal(value.response.status, 503); assert.equal(value.response.headers["retry-after"], "1");
    assert.equal(authErrorMessage(value), "Actual backend service message"); return true;
  });
});
await check("Missing envelope message never promotes a nested credential error for 503", () => {
  const data = readApiResult({ success: false, code: 503, result: { message: "Invalid email or password." } });
  assert.equal(data.message, undefined);
  assert.match(authErrorMessage({ response: { status: 503, data } }), /temporarily unavailable/);
});
await check("Successful, entity-key and legacy responses retain their shapes", () => {
  const legacy = { products: [] }; assert.equal(readApiResult(legacy), legacy);
  const entity = { id: "user", message: "Entity field" };
  assert.equal(readApiResult({ success: true, code: 200, message: "success", result: entity }, "user").user, entity);
  assert.equal(readApiResult({ success: true, code: 200, message: "success", result: entity }).message, "Entity field");
});
fs.mkdirSync("work/login-selected-validation", { recursive: true });
fs.writeFileSync("work/login-selected-validation/unit.json", JSON.stringify({ at: new Date().toISOString(), checks }, null, 2));
console.log(`${checks.length} auth message checks passed`);

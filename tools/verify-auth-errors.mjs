import fs from "node:fs";
import assert from "node:assert/strict";
import { authErrorMessage, authRetryAfterSeconds, rethrowAuthServiceError } from "../../miroir/frontend-java/src/api/authErrors.js";

let checks = 0;
for (const status of [429, 500, 503]) {
  assert.throws(() => rethrowAuthServiceError({ response: { status } }));
  checks++;
}
for (const status of [401, 403]) {
  assert.doesNotThrow(() => rethrowAuthServiceError({ response: { status } }));
  checks++;
}
const network = Object.assign(new Error("Network Error"), { isAxiosError: true });
assert.throws(() => rethrowAuthServiceError(network)); checks++;
assert.match(authErrorMessage(network), /Cannot connect/); checks++;
assert.equal(authErrorMessage({ response: { status: 429, data: { message: "Limit" }, headers: { "retry-after": "7" } } }), "Limit"); checks++;
assert.equal(authRetryAfterSeconds({ response: { status: 429, headers: { "retry-after": "7" } } }), 7); checks++;
assert.equal(authErrorMessage({ response: { status: 429, data: { message: "Limit" } } }), "Limit"); checks++;
assert.equal(authErrorMessage(new Error("Passwords do not match.")), "Passwords do not match."); checks++;
fs.writeFileSync("work/auth-rate-validation/frontend-helper.json", JSON.stringify({ checks, status: "passed" }, null, 2));
console.log(`${checks} auth error helper assertions passed`);

# Typed HTTP responses and shared API result

All JSON endpoints return a shared envelope with four fields:

```json
{
  "success": true,
  "message": "success",
  "code": 200,
  "result": { "id": "product-id", "name": "Product" }
}
```

This envelope change was explicitly approved. Routes, request contracts, HTTP status codes, business payloads and database schemas remain unchanged. Single resources and arrays are placed directly in result; paginated or multi-part payloads retain their named fields inside result. Binary XLSX/PDF downloads remain binary responses.

- ResultMessage<T> is immutable; ResultUtil creates a new response per call. code matches the actual HTTP status, including 201 creation, 403 subscription failures and 429 rate limits.
- Response models live in each controller feature's response package. Nested products, orders, billing and reporting values have declared fields rather than Object/Map payloads.
- ResponseMapper converts existing application projections at the HTTP boundary. ResponseDto and ResponseFieldFilter preserve omitted fields versus explicit null without per-field input wrappers. Unknown projection fields fail mapping rather than disappearing silently.
- GlobalExceptionHandler uses @RestControllerAdvice to translate domain/application/provider errors. Basic errors use result:null; structured details such as subscriptionRequired or retryAfterSeconds live inside result. Retry-After headers and HTTP status codes are retained.
- Authentication errors happen before MVC advice; ApiSecurityErrors writes the same shared envelope at the security boundary.
- frontend-java uses explicit resultRequest/readApiResult adapters in its API services. Components retain their existing view-data contract, including chat messages, import failures and subscription errors. The original frontend directory is untouched.

Controller layout uses one method parameter per line, four-space continuation indentation and descriptive response locals. Long calls wrap by argument; a variable declaration stays with the method name. The formatting tool checks Java AST equality before writing whitespace changes.

Validation logs and exact counts are recorded in work/standard-result-validation-20261205.json. Test providers and MongoDB are local fixtures; these results do not certify live provider availability or Atlas production behavior.

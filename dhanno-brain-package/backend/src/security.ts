import { timingSafeEqual } from "node:crypto";

export type BearerTokenCheck = "not_configured" | "invalid" | "valid";

export function checkBearerToken(
  authorizationHeader: string | undefined,
  expectedToken: string,
): BearerTokenCheck {
  if (!expectedToken) return "not_configured";
  if (!authorizationHeader?.startsWith("Bearer ")) return "invalid";

  const supplied = Buffer.from(authorizationHeader.slice(7));
  const expected = Buffer.from(expectedToken);
  if (supplied.length !== expected.length) return "invalid";
  return timingSafeEqual(supplied, expected) ? "valid" : "invalid";
}

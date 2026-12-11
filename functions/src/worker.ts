import { buildCloudflareContext } from "./cloudflareContext";
import { createApiHandler } from "./router";
import { RuntimeEnv } from "./types";

export interface CloudflareExecutionContext {
  waitUntil(promise: Promise<unknown>): void;
  passThroughOnException(): void;
}

const CORS_HEADERS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, PUT, PATCH, DELETE, OPTIONS",
  "Access-Control-Allow-Headers":
    "Content-Type, Authorization, X-Bootstrap-Secret, X-Billing-Webhook-Secret, X-Telegram-Bot-Api-Secret-Token",
  "Access-Control-Max-Age": "86400",
};

export default {
  async fetch(request: Request, env: RuntimeEnv, _ctx: CloudflareExecutionContext): Promise<Response> {
    if (request.method.toUpperCase() === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    const url = new URL(request.url);
    const headers: Record<string, string | undefined> = {};
    request.headers.forEach((value, key) => {
      headers[key.toLowerCase()] = value;
    });

    const query: Record<string, string | undefined> = {};
    url.searchParams.forEach((value, key) => {
      query[key] = value;
    });

    let body: any = {};
    const method = request.method.toUpperCase();
    if (method !== "GET" && method !== "HEAD") {
      const rawText = await request.text();
      if (rawText.trim().length > 0) {
        try {
          body = JSON.parse(rawText);
        } catch {
          return new Response(
            JSON.stringify({ error: "INVALID_JSON", message: "Request body must be valid JSON." }),
            {
              status: 400,
              headers: { "Content-Type": "application/json; charset=utf-8", ...CORS_HEADERS },
            }
          );
        }
      }
    }

    let statusCode = 200;
    let jsonPayload: unknown = { ok: true };

    const handler = createApiHandler(buildCloudflareContext(env));
    await handler(
      {
        method,
        path: url.pathname,
        headers,
        query,
        body,
      },
      {
        status(code: number) {
          statusCode = code;
          return this;
        },
        json(payload: unknown) {
          jsonPayload = payload;
        },
      }
    );

    return new Response(JSON.stringify(jsonPayload), {
      status: statusCode,
      headers: {
        "Content-Type": "application/json; charset=utf-8",
        ...CORS_HEADERS,
      },
    });
  },
};

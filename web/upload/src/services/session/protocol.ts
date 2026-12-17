/** 把手机错误体变成页面上的一句说明。 */

export function serverError(body: unknown, status: number): string {
  if (body && typeof body === "object" && "error" in body && typeof body.error === "string" && body.error.trim()) {
    return body.error;
  }
  return `设备返回 HTTP ${status}`;
}

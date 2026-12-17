/** 与业务无关的查询串、JSON 和延时。 */

export function withQuery(path: string, parameters?: Record<string, string>): string {
  if (!parameters) return path;
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(parameters)) query.set(key, value);
  const text = query.toString();
  return text ? `${path}?${text}` : path;
}

export function parseJson(text: string): unknown {
  try {
    return JSON.parse(text) as unknown;
  } catch {
    return null;
  }
}

export function delay(ms: number): Promise<void> {
  return new Promise((resolve) => globalThis.setTimeout(resolve, ms));
}

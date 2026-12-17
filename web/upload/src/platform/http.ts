import { withQuery } from "@/shared/lib";

export async function exchange(
  path: string,
  parameters: Record<string, string> | undefined,
  method: string,
): Promise<{ status: number; text: string }> {
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), 15000);
  try {
    const response = await fetch(withQuery(path, parameters), { method, cache: "no-store", signal: controller.signal });
    return { status: response.status, text: await response.text() };
  } catch (error) {
    if (error instanceof DOMException && error.name === "AbortError") throw new Error("连接超时，请检查手机服务和网络");
    throw new Error("无法连接文件服务，请检查手机服务和网络");
  } finally {
    window.clearTimeout(timer);
  }
}

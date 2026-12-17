/** 跨边界共享的纯展示原语。只放容量与时间的格式，不放用例、页面文案或浏览器能力。 */

export function formatBytes(input: unknown): string {
  const bytes = Number(input);
  if (!Number.isFinite(bytes) || bytes < 0) return "大小未知";
  if (bytes < 1024) return `${bytes} B`;
  const units = ["KiB", "MiB", "GiB", "TiB", "PiB"];
  let value = bytes / 1024;
  let index = 0;
  while (value >= 1024 && index < units.length - 1) {
    value /= 1024;
    index += 1;
  }
  return `${value.toFixed(value >= 10 ? 1 : 2)} ${units[index]}`;
}

const dateFormatter = typeof Intl !== "undefined" && Intl.DateTimeFormat
  ? new Intl.DateTimeFormat("zh-CN", {
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
      hour12: false,
    })
  : null;

export function formatDate(value: unknown): string {
  if (value === null || value === undefined || value === "") return "修改时间未知";
  const date = new Date(value as string | number);
  if (Number.isNaN(date.getTime())) return "修改时间未知";
  return dateFormatter ? dateFormatter.format(date) : date.toLocaleString("zh-CN");
}

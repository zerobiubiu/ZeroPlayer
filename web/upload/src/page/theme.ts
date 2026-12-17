import { createTheme, type MantineColorsTuple } from "@mantine/core";

const violet: MantineColorsTuple = [
  "#f4f1ff",
  "#e6e0ff",
  "#c9bdf6",
  "#ab97ef",
  "#9176e8",
  "#7d60e4",
  "#5b4bce",
  "#4c3db6",
  "#41349a",
  "#352b80",
];

const ink: MantineColorsTuple = [
  "#f1eef7",
  "#d5d0e4",
  "#a9a4bd",
  "#8d88a3",
  "#534e68",
  "#3a364c",
  "#2c2a3a",
  "#201f2b",
  "#181720",
  "#0f0e14",
];

export const theme = createTheme({
  primaryColor: "violet",
  primaryShade: { light: 6, dark: 3 },
  fontFamily: 'system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif',
  defaultRadius: "md",
  cursorType: "pointer",
  colors: { violet, dark: ink },
  headings: { fontFamily: 'system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif' },
});

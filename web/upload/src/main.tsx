import "@mantine/core/styles.css";
import "./page/styles.css";
import { createRoot } from "react-dom/client";
import { App } from "./page/App";
import { UploadStore } from "./page/store";

const root = document.getElementById("root");
if (root) createRoot(root).render(<App store={new UploadStore()} />);

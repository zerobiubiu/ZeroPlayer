import { createRoot } from "react-dom/client";
import { createSession } from "./app";
import { TransferPage } from "./pages/transfer";

const root = document.getElementById("root");
if (root) createRoot(root).render(<TransferPage store={createSession()} />);

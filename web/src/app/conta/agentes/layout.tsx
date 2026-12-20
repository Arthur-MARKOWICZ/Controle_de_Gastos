import type { Metadata } from "next";
import { PAGE_TITLES } from "../../page-titles";

// O código de pareamento vai na URL: sem referrer para não vazar para outros sites.
export const metadata: Metadata = {
  title: PAGE_TITLES.agentes,
  referrer: "no-referrer",
};

export default function AgentsLayout({ children }: { children: React.ReactNode }) {
  return children;
}

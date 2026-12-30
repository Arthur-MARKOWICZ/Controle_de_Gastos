import type { Metadata } from "next";
import { PAGE_TITLES } from "../../page-titles";

export const metadata: Metadata = {
  title: PAGE_TITLES.dividirRenda,
};

export default function DividirRendaLayout({ children }: { children: React.ReactNode }) {
  return children;
}

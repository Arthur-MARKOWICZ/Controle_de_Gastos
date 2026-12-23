import type { Metadata } from "next";
import { PAGE_TITLES } from "../page-titles";

export const metadata: Metadata = {
  title: PAGE_TITLES.assinaturas,
};

export default function AssinaturasLayout({ children }: { children: React.ReactNode }) {
  return children;
}

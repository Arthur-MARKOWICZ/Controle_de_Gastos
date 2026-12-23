import type { Metadata } from "next";
import { PAGE_TITLES } from "../page-titles";

export const metadata: Metadata = {
  title: PAGE_TITLES.negocio,
};

export default function NegocioLayout({ children }: { children: React.ReactNode }) {
  return children;
}

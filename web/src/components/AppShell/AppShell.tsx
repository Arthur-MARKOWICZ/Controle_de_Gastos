"use client";

import { useEffect, useRef, useState, type ComponentType } from "react";
import Link from "next/link";
import { ThemeSelector } from "../../theme/ThemeSelector";
import { useOptionalModules } from "../../hooks/optional-modules";
import { BrandMark } from "../ui/BrandMark";
import { Dialog } from "../ui/Dialog";
import {
  BotIcon,
  CalendarIcon,
  ChartBarIcon,
  GearIcon,
  HomeIcon,
  MoreIcon,
  PlusIcon,
  ReceiptIcon,
  TargetIcon,
  TrendUpIcon,
  WalletIcon,
} from "../ui/NavIcons";
import styles from "./AppShell.module.css";

type Destination = "overview" | "envelopes" | "goals" | "annual" | "subscriptions" | "business" | "expenses" | "reports" | "carteira" | "settings" | "agents";

type NavItem = {
  id: Destination;
  href: string;
  label: string;
  monthAware?: boolean;
  Icon: ComponentType<{ className?: string }>;
};

const MORE_DESTINATIONS: Destination[] = ["annual", "subscriptions", "reports", "business", "settings", "agents"];

const MOBILE_PRIMARY: NavItem[] = [
  { id: "overview", href: "/", label: "Visão geral", monthAware: true, Icon: HomeIcon },
  { id: "envelopes", href: "/verbas", label: "Verbas", monthAware: true, Icon: WalletIcon },
  { id: "expenses", href: "/gastos", label: "Histórico", Icon: ReceiptIcon },
  { id: "goals", href: "/metas", label: "Metas", Icon: TargetIcon },
];

function isTypingTarget(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) return false;
  const tag = target.tagName;
  return tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || target.isContentEditable;
}

/** AppShell só monta no cliente, depois de ProtectedPage restaurar a sessão. */
function readNarrowViewport(): boolean {
  return typeof window !== "undefined"
    && typeof window.matchMedia === "function"
    && window.matchMedia("(max-width: 64rem)").matches;
}

export function AppShell({
  current,
  email,
  month,
  onLogout,
  onQuickExpense,
  children,
}: {
  current: Destination;
  email: string;
  month?: string;
  onLogout(): void;
  onQuickExpense?: () => void;
  children: React.ReactNode;
}) {
  const { modules } = useOptionalModules();
  const isWealthArea = current === "carteira";
  const showAreaSwitcher = modules.carteira || current === "carteira";
  const [moreOpen, setMoreOpen] = useState(false);
  const [narrow, setNarrow] = useState(readNarrowViewport);
  const moreActive = MORE_DESTINATIONS.includes(current);
  const shellRef = useRef<HTMLDivElement>(null);
  const sidebarRef = useRef<HTMLElement>(null);

  useEffect(() => {
    if (typeof window.matchMedia !== "function") return;
    const media = window.matchMedia("(max-width: 64rem)");
    const update = () => setNarrow(media.matches);
    update();
    media.addEventListener("change", update);
    return () => media.removeEventListener("change", update);
  }, []);

  const budgetGroups: Array<{ label: string; items: NavItem[] }> = [
    {
      label: "Dia a dia",
      items: [
        { id: "overview", href: "/", label: "Visão geral", monthAware: true, Icon: HomeIcon },
        { id: "envelopes", href: "/verbas", label: "Verbas", monthAware: true, Icon: WalletIcon },
        { id: "expenses", href: "/gastos", label: "Histórico", Icon: ReceiptIcon },
      ],
    },
    {
      label: "Planejamento",
      items: [
        { id: "goals", href: "/metas", label: "Metas", Icon: TargetIcon },
        { id: "annual", href: "/gastos-anuais", label: "Gastos anuais", Icon: CalendarIcon },
        { id: "subscriptions", href: "/assinaturas", label: "Assinaturas", Icon: ReceiptIcon },
        { id: "reports", href: "/relatorios", label: "Relatórios", Icon: ChartBarIcon },
        ...(modules.business ? [{ id: "business" as const, href: "/negocio", label: "Negócio", Icon: WalletIcon }] : []),
      ],
    },
    {
      label: "Conta",
      items: [
        { id: "settings", href: "/configuracoes", label: "Configurações", Icon: GearIcon },
        ...(modules.agents ? [{ id: "agents" as const, href: "/conta/agentes", label: "Agentes de IA", Icon: BotIcon }] : []),
      ],
    },
  ];

  const wealthGroups: Array<{ label: string; items: NavItem[] }> = [
    {
      label: "Patrimônio",
      items: [
        { id: "carteira", href: "/carteira", label: "Carteira", Icon: TrendUpIcon },
      ],
    },
    {
      label: "Conta",
      items: [
        { id: "settings", href: "/configuracoes", label: "Configurações", Icon: GearIcon },
        ...(modules.agents ? [{ id: "agents" as const, href: "/conta/agentes", label: "Agentes de IA", Icon: BotIcon }] : []),
      ],
    },
  ];

  const groups = isWealthArea ? wealthGroups : budgetGroups;
  const morePlanning = budgetGroups[1].items.filter((item) => item.id !== "goals");
  const moreAccount = budgetGroups[2].items;

  useEffect(() => {
    const shell = shellRef.current;
    const sidebar = sidebarRef.current;
    if (!shell || !sidebar || typeof ResizeObserver === "undefined") return;
    const narrow = window.matchMedia("(max-width: 64rem)");
    const update = () => shell.style.setProperty("--app-sticky-top", narrow.matches ? `${sidebar.offsetHeight}px` : "0px");
    const observer = new ResizeObserver(update);
    observer.observe(sidebar);
    narrow.addEventListener("change", update);
    update();
    return () => {
      observer.disconnect();
      narrow.removeEventListener("change", update);
    };
  }, []);

  useEffect(() => {
    if (!onQuickExpense || isWealthArea) return;
    function onKeyDown(event: KeyboardEvent) {
      if (isTypingTarget(event.target)) return;
      if (event.key.toLowerCase() !== "n" || event.altKey) return;
      const withModifier = event.metaKey || event.ctrlKey;
      const plain = !event.metaKey && !event.ctrlKey;
      if (!withModifier && !plain) return;
      event.preventDefault();
      onQuickExpense?.();
    }
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [onQuickExpense, isWealthArea]);

  function resolveHref(item: NavItem) {
    if (!month || !item.monthAware) return item.href;
    return `${item.href}?month=${month}`;
  }

  return (
    <div className={`${styles.shell}${showAreaSwitcher ? ` ${styles.shellWithArea}` : ""}`} ref={shellRef}>
      <a className={styles.skipLink} href="#conteudo">Ir para o conteúdo</a>
      <aside
        className={`${styles.sidebar}${showAreaSwitcher ? ` ${styles.sidebarWithArea}` : ""}`}
        ref={sidebarRef}
      >
        <Link className={styles.brand} href="/" aria-label="Verbas, visão geral">
          <span className={styles.brandMark} aria-hidden="true">
            <BrandMark size={22} />
          </span>
          <span><strong>Verbas</strong><small>painel financeiro</small></span>
        </Link>

        {showAreaSwitcher && (
          <div className={styles.areaSwitcher} role="group" aria-label="Área do aplicativo">
            <Link href="/" aria-current={!isWealthArea ? "true" : undefined}>Orçamento</Link>
            <Link href="/carteira" aria-current={isWealthArea ? "true" : undefined}>Patrimônio</Link>
          </div>
        )}

        {onQuickExpense && !isWealthArea && (
          <button
            type="button"
            className={styles.quickAction}
            onClick={onQuickExpense}
          >
            <PlusIcon className={styles.quickActionIcon} />
            <span>Registrar gasto</span>
          </button>
        )}

        <nav className={styles.nav} aria-label="Navegação principal" hidden={narrow}>
          {groups.map((group) => (
            <div key={group.label} className={styles.navGroup}>
              <span className={styles.navGroupLabel} aria-hidden="true">{group.label}</span>
              <ul className={styles.navList}>
                {group.items.map((item) => {
                  const { id, label, Icon } = item;
                  return (
                    <li key={id}>
                      <Link href={resolveHref(item)} aria-current={current === id ? "page" : undefined}>
                        <Icon className={styles.navIcon} />
                        <span>{label}</span>
                      </Link>
                    </li>
                  );
                })}
              </ul>
            </div>
          ))}
        </nav>

        <nav
          className={`${styles.mobileNav}${isWealthArea ? ` ${styles.mobileNavWealth}` : ""}`}
          aria-label="Navegação principal"
          hidden={!narrow}
        >
          {isWealthArea ? (
            wealthGroups.flatMap((group) => group.items).map((item) => {
              const { id, label, Icon } = item;
              return (
                <Link key={id} href={resolveHref(item)} aria-current={current === id ? "page" : undefined}>
                  <Icon className={styles.navIcon} />
                  <span>{label}</span>
                </Link>
              );
            })
          ) : (
            <>
              {MOBILE_PRIMARY.map((item) => {
                const { id, label, Icon } = item;
                return (
                  <Link key={id} href={resolveHref(item)} aria-current={current === id ? "page" : undefined}>
                    <Icon className={styles.navIcon} />
                    <span>{label}</span>
                  </Link>
                );
              })}
              <button
                type="button"
                className={moreActive ? styles.moreActive : undefined}
                aria-haspopup="dialog"
                aria-expanded={moreOpen}
                aria-controls="mobile-more-nav"
                aria-label={moreActive ? "Mais destinos (página atual neste menu)" : "Mais destinos"}
                onClick={() => setMoreOpen(true)}
              >
                <MoreIcon className={styles.navIcon} />
                <span>Mais</span>
              </button>
            </>
          )}
        </nav>

        <div className={styles.sidebarFooter}>
          <ThemeSelector />
          <div className={styles.account}>
            <span className={styles.avatar} aria-hidden="true">{email.slice(0, 1).toUpperCase()}</span>
            <span>
              <strong>{email}</strong>
              <button type="button" onClick={onLogout}>Sair da conta</button>
            </span>
          </div>
        </div>
      </aside>
      <main id="conteudo" className={styles.main}>{children}</main>

      {!isWealthArea && (
        <Dialog open={moreOpen} onClose={() => setMoreOpen(false)} title="Mais">
          <div id="mobile-more-nav" className={styles.moreSheet}>
            <section aria-labelledby="more-planning">
              <h3 id="more-planning">Planejamento</h3>
              <ul>
                {morePlanning.map((item) => (
                  <li key={item.id}>
                    <Link
                      href={resolveHref(item)}
                      aria-current={current === item.id ? "page" : undefined}
                      onClick={() => setMoreOpen(false)}
                    >
                      {item.label}
                    </Link>
                  </li>
                ))}
              </ul>
            </section>
            <section aria-labelledby="more-account">
              <h3 id="more-account">Conta</h3>
              <ul>
                {moreAccount.map((item) => (
                  <li key={item.id}>
                    <Link
                      href={resolveHref(item)}
                      aria-current={current === item.id ? "page" : undefined}
                      onClick={() => setMoreOpen(false)}
                    >
                      {item.label}
                    </Link>
                  </li>
                ))}
              </ul>
            </section>
          </div>
        </Dialog>
      )}
    </div>
  );
}

"use client";

import { type FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { useAuth } from "../../auth/auth-context";
import {
  ApiError,
  type AssetType,
  type CdbIndexer,
  createApiClient,
  type FixedIncomeProduct,
  type InvestmentIncomeDTO,
  type MoneyDTO,
  type PortfolioCdbPositionDTO,
  type PortfolioStockPositionDTO,
  type PortfolioSummaryDTO,
} from "../../lib/api";
import { formatDateLabel, formatQuoteDate, todaySaoPaulo } from "../../lib/dates";
import { formatBRL, formatBRLInputMask, isValidBRL } from "../../lib/money";
import { AppShell } from "../AppShell/AppShell";
import { HiddenModuleNotice } from "../HiddenModuleNotice/HiddenModuleNotice";
import { Button } from "../ui/Button";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { Dialog } from "../ui/Dialog";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import { PageHeader } from "../ui/PageHeader";
import { useToast } from "../ui/ToastProvider";
import { Comparison } from "./Comparison";
import { Evolution } from "./Evolution";
import { ImportDialog } from "./ImportDialog";
import { normalizeMoneyInput, parseAnnualRatePercentToDecimal, parseCdiPercent } from "./inputs";
import { incomeTypeLabels, treasuryLabel } from "./labels";
import { IncomeDialog, SavingsDialog, TreasuryDialog } from "./ProductDialogs";
import styles from "./CarteiraPage.module.css";

type Props = { email: string; onLogout(): void };

type DeleteKind = "stock" | "cdb" | "treasury" | "savings" | "income";
type DeleteTarget = { kind: DeleteKind; id: string; label: string };

const deletedMessages: Record<DeleteKind, string> = {
  stock: "Lote excluído da sua carteira.",
  cdb: "CDB excluído da sua carteira.",
  treasury: "Título do Tesouro excluído da sua carteira.",
  savings: "Depósito excluído da sua carteira.",
  income: "Provento excluído.",
};

const assetTypeNames: Record<AssetType, string> = { STOCK: "Ação", FII: "FII", FIAGRO: "Fiagro" };

const assetTypeOptions = Object.entries(assetTypeNames).map(([value, label]) => (
  <option key={value} value={value}>
    {label}
  </option>
));

type AssetTab = "ALL" | "STOCKS" | "FIIS" | "FIAGROS" | "CDBS" | "TREASURY" | "SAVINGS";

function pnlToneClass(amount: string): string {
  if (amount.startsWith("-")) return styles.negative;
  if (amount === "0.00") return "";
  return styles.positive;
}

/** "110.00" -> "110% do CDI"; "110.50" -> "110,5% do CDI". */
function cdbIndexerLabel(cdb: PortfolioCdbPositionDTO): string {
  if (cdb.indexer !== "CDI" || !cdb.cdiPercent) return "Prefixado";
  return `${cdb.cdiPercent.replace(/\.00$/, "").replace(/(\.\d)0$/, "$1").replace(".", ",")}% do CDI`;
}

export function CarteiraPage({ email, onLogout }: Props) {
  const { client } = useAuth();
  const { showToast } = useToast();
  const api = useMemo(() => createApiClient(client), [client]);
  const [summary, setSummary] = useState<PortfolioSummaryDTO | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [stockDialogOpen, setStockDialogOpen] = useState(false);
  const [stockTicker, setStockTicker] = useState("");
  const [stockQuantity, setStockQuantity] = useState("");
  const [stockUnitPrice, setStockUnitPrice] = useState("");
  const [stockPurchaseDate, setStockPurchaseDate] = useState("");
  const [stockAssetType, setStockAssetType] = useState<AssetType>("STOCK");
  const [stockError, setStockError] = useState<string | null>(null);
  const [stockBusy, setStockBusy] = useState(false);

  const [classBusy, setClassBusy] = useState(false);
  const [classDrafts, setClassDrafts] = useState<Partial<Record<string, AssetType>>>({});

  const [cdbDialogOpen, setCdbDialogOpen] = useState(false);
  const [cdbProduct, setCdbProduct] = useState<FixedIncomeProduct>("CDB");
  const [cdbPrincipal, setCdbPrincipal] = useState("");
  const [cdbIndexer, setCdbIndexer] = useState<CdbIndexer>("PREFIXED");
  const [cdbAnnualRate, setCdbAnnualRate] = useState("");
  const [cdbCdiPercent, setCdbCdiPercent] = useState("");
  const [cdbStartDate, setCdbStartDate] = useState("");
  const [cdbMaturityDate, setCdbMaturityDate] = useState("");
  const [cdbError, setCdbError] = useState<string | null>(null);
  const [cdbBusy, setCdbBusy] = useState(false);

  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);
  const [assetTab, setAssetTab] = useState<AssetTab>("ALL");
  const [productDialog, setProductDialog] = useState<"treasury" | "savings" | "income" | "import" | null>(null);
  const [incomes, setIncomes] = useState<InvestmentIncomeDTO[] | null>(null);
  const [incomesError, setIncomesError] = useState(false);

  const loadIncomes = useCallback(
    () =>
      api
        .listIncomes()
        .then((data) => {
          setIncomes(data);
          setIncomesError(false);
        })
        .catch(() => setIncomesError(true)),
    [api],
  );

  useEffect(() => {
    void loadIncomes();
  }, [loadIncomes]);

  const loadSummary = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await api.getPortfolioSummary();
      setSummary(data);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Não foi possível carregar sua carteira.");
    } finally {
      setLoading(false);
    }
  }, [api]);

  useEffect(() => {
    let cancelled = false;
    api
      .getPortfolioSummary()
      .then((data) => {
        if (!cancelled) {
          setSummary(data);
          setError(null);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof ApiError ? err.message : "Não foi possível carregar sua carteira.");
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [api]);

  function productSaved(message: string) {
    setProductDialog(null);
    setFeedback(message);
    showToast(message);
    void loadIncomes();
    void loadSummary();
  }

  function openStockDialog() {
    setStockAssetType("STOCK");
    setStockTicker("");
    setStockQuantity("");
    setStockUnitPrice("");
    setStockPurchaseDate(todaySaoPaulo());
    setStockError(null);
    setStockDialogOpen(true);
  }

  function openCdbDialog() {
    setCdbProduct("CDB");
    setCdbPrincipal("");
    setCdbIndexer("PREFIXED");
    setCdbAnnualRate("");
    setCdbCdiPercent("");
    setCdbStartDate(todaySaoPaulo());
    setCdbMaturityDate("");
    setCdbError(null);
    setCdbDialogOpen(true);
  }

  async function submitStock(event: FormEvent) {
    event.preventDefault();
    const quantity = Number.parseInt(stockQuantity.trim(), 10);
    const amount = normalizeMoneyInput(stockUnitPrice);
    if (!Number.isInteger(quantity) || quantity <= 0) {
      setStockError("Informe uma quantidade inteira positiva.");
      return;
    }
    if (!isValidBRL(amount)) {
      setStockError("Informe o preço unitário em reais (ex.: 10,00).");
      return;
    }
    setStockBusy(true);
    setStockError(null);
    try {
      await api.registerStockLot({
        ticker: stockTicker.trim().toUpperCase(),
        quantity,
        unitPrice: { amount, currency: "BRL" },
        purchaseDate: stockPurchaseDate.trim(),
        ...(stockAssetType === "STOCK" ? {} : { assetType: stockAssetType }),
      });
      setStockDialogOpen(false);
      const msg = `Lote de ${stockAssetType === "STOCK" ? "ação" : assetTypeNames[stockAssetType]} cadastrado na sua carteira.`;
      setFeedback(msg);
      showToast(msg);
      await loadSummary();
    } catch (err) {
      setStockError(err instanceof ApiError ? err.message : "Não foi possível cadastrar o lote de ação.");
    } finally {
      setStockBusy(false);
    }
  }

  async function changeClass(ticker: string, assetType: AssetType) {
    if (classBusy) return;
    setClassBusy(true);
    setError(null);
    try {
      await api.changeStockAssetType(ticker, assetType);
      const msg = `${ticker} agora está como ${assetTypeNames[assetType]}.`;
      setFeedback(msg);
      showToast(msg);
      setAssetTab("ALL");
      await loadSummary();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Não foi possível alterar a classe do ativo.");
      // o botão some junto com o rascunho; devolve o foco ao select
      document.getElementById(`classe-${ticker}`)?.focus();
    } finally {
      setClassDrafts((drafts) => ({ ...drafts, [ticker]: undefined }));
      setClassBusy(false);
    }
  }

  async function submitCdb(event: FormEvent) {
    event.preventDefault();
    const amount = normalizeMoneyInput(cdbPrincipal);
    if (!isValidBRL(amount)) {
      setCdbError("Informe o valor aplicado em reais (ex.: 10.000,00).");
      return;
    }
    const annualRate = cdbIndexer === "PREFIXED" ? parseAnnualRatePercentToDecimal(cdbAnnualRate) : null;
    const cdiPercent = cdbIndexer === "CDI" ? parseCdiPercent(cdbCdiPercent) : null;
    if (cdbIndexer === "PREFIXED" && !annualRate) {
      setCdbError("Informe uma taxa anual válida em percentual (ex.: 12,50).");
      return;
    }
    if (cdbIndexer === "CDI" && !cdiPercent) {
      setCdbError("Informe um percentual do CDI válido, de 0,01 a 300 (ex.: 110).");
      return;
    }
    setCdbBusy(true);
    setCdbError(null);
    try {
      await api.registerCdb({
        ...(cdbProduct === "CDB" ? {} : { product: cdbProduct }),
        principal: { amount, currency: "BRL" },
        ...(cdiPercent ? { indexer: "CDI" as const, cdiPercent } : { annualRate: annualRate! }),
        startDate: cdbStartDate.trim(),
        maturityDate: cdbMaturityDate.trim(),
      });
      setCdbDialogOpen(false);
      const msg = `${cdbProduct} cadastrado na sua carteira.`;
      setFeedback(msg);
      showToast(msg);
      await loadSummary();
    } catch (err) {
      setCdbError(err instanceof ApiError ? err.message : "Não foi possível cadastrar o CDB.");
    } finally {
      setCdbBusy(false);
    }
  }

  async function confirmDelete() {
    if (!deleteTarget) return;
    setDeleteBusy(true);
    setError(null);
    try {
      const remove = {
        stock: api.deleteStockLot,
        cdb: api.deleteCdb,
        treasury: api.deleteTreasuryPosition,
        savings: api.deleteSavingsDeposit,
        income: api.deleteIncome,
      }[deleteTarget.kind];
      await remove(deleteTarget.id);
      const msg = deletedMessages[deleteTarget.kind];
      setFeedback(msg);
      showToast(msg);
      if (deleteTarget.kind === "income") await loadIncomes();
      setDeleteTarget(null);
      await loadSummary();
    } catch (err) {
      setDeleteTarget(null);
      setError(err instanceof ApiError ? err.message : "Não foi possível excluir a posição.");
    } finally {
      setDeleteBusy(false);
    }
  }

  const fiis = summary?.fiis ?? [];
  const fiagros = summary?.fiagros ?? [];
  const treasuries = summary?.treasuries ?? [];
  const savings = summary?.savings ?? [];
  const isEmpty =
    summary !== null &&
    summary.stocks.length + summary.cdbs.length + fiis.length + fiagros.length + treasuries.length + savings.length === 0;
  // nulo = sem acesso premium; ausente não mostra nada
  const netNote =
    summary?.totalNet === null ? (
      <p className={styles.meta}>O líquido estimado não está disponível no seu plano.</p>
    ) : null;

  function netRows(net: { iof?: MoneyDTO | null; incomeTax?: MoneyDTO | null; netValue?: MoneyDTO | null }) {
    if (summary?.totalNet === null || !net.netValue) return null;
    return [
      ["IOF estimado", net.iof],
      ["IR estimado", net.incomeTax],
      ["Líquido estimado", net.netValue],
    ].map(([label, money]) => (
      <div key={label as string} className={styles.kv}>
        <dt>{label as string}</dt>
        <dd>{money ? formatBRL((money as MoneyDTO).amount) : "—"}</dd>
      </div>
    ));
  }

  function quotedSection(
    slug: string,
    heading: string,
    one: string,
    many: string,
    assetType: AssetType,
    positions: PortfolioStockPositionDTO[],
  ) {
    return (
              <section className={styles.section} aria-labelledby={`carteira-${slug}-heading`}>
                <div className={styles.sectionHeader}>
                  <h2 id={`carteira-${slug}-heading`}>{heading}</h2>
                  <span className={styles.sectionNote}>
                    Posições agregadas por ticker B3. Cotações atualizadas só ao fim do pregão, não em tempo real.
                  </span>
                </div>
                <ul className={styles.cardList}>
                  {positions.map((stock: PortfolioStockPositionDTO) => (
                    <li key={stock.ticker} className={styles.card}>
                      <div className={styles.cardTop}>
                        <div>
                          <p className={styles.ticker}>{stock.ticker}</p>
                          <p className={styles.meta}>
                            {stock.quantity} {stock.quantity === 1 ? one : many} · Preço médio{" "}
                            {formatBRL(stock.averagePrice.amount)}
                          </p>
                        </div>
                        <div className={styles.classControl}>
                          <select
                            id={`classe-${stock.ticker}`}
                            className={styles.classSelect}
                            aria-label={`Classe de ${stock.ticker}`}
                            value={classDrafts[stock.ticker] ?? assetType}
                            onChange={(event) => {
                              const next = event.target.value as AssetType;
                              setClassDrafts((drafts) => ({ ...drafts, [stock.ticker]: next }));
                            }}
                          >
                            {assetTypeOptions}
                          </select>
                          {(classDrafts[stock.ticker] ?? assetType) !== assetType && (
                            // aria-disabled em vez de disabled: não tira o foco durante o envio
                            <Button
                              variant="secondary"
                              aria-label={`Salvar classe de ${stock.ticker}`}
                              aria-disabled={classBusy}
                              onClick={() => void changeClass(stock.ticker, classDrafts[stock.ticker]!)}
                            >
                              Salvar classe
                            </Button>
                          )}
                        </div>
                      </div>
                      <dl className={styles.kvGrid}>
                        <div className={styles.kv}>
                          <dt>Custo de aquisição</dt>
                          <dd>{formatBRL(stock.acquisitionCost.amount)}</dd>
                        </div>
                        <div className={styles.kv}>
                          <dt>Valor atual</dt>
                          <dd>
                            {stock.currentValue ? (
                              <>
                                {formatBRL(stock.currentValue.amount)}
                                {stock.quotedAt ? (
                                  <span className={styles.muted}> · Cotado em {formatQuoteDate(stock.quotedAt)}</span>
                                ) : null}
                              </>
                            ) : (
                              <span className={styles.muted}>Sem cotação</span>
                            )}
                          </dd>
                        </div>
                        <div className={styles.kv}>
                          <dt>Resultado</dt>
                          <dd className={stock.pnl ? pnlToneClass(stock.pnl.amount) : styles.muted}>
                            {stock.pnl ? formatBRL(stock.pnl.amount) : "Sem cotação"}
                          </dd>
                        </div>
                      </dl>
                      <div className={styles.tableWrap}>
                        <table className={styles.lotsTable} aria-label={`Lotes de ${stock.ticker}`}>
                          <thead>
                            <tr>
                              <th>Compra</th>
                              <th className={styles.numCol}>Qtd</th>
                              <th className={styles.numCol}>Preço unit.</th>
                              <th className={styles.numCol}>Custo</th>
                              <th className={styles.numCol}>Ação</th>
                            </tr>
                          </thead>
                          <tbody>
                            {stock.lots.map((lot) => (
                              <tr key={lot.id}>
                                <td>{lot.purchaseDate}</td>
                                <td className={styles.numCol}>{lot.quantity}</td>
                                <td className={styles.numCol}>{formatBRL(lot.unitPrice.amount)}</td>
                                <td className={styles.numCol}>{formatBRL(lot.acquisitionCost.amount)}</td>
                                <td className={styles.numCol}>
                                  <Button
                                    variant="text"
                                    onClick={() =>
                                      setDeleteTarget({
                                        kind: "stock",
                                        id: lot.id,
                                        label: `o lote de ${stock.ticker} (${lot.quantity} em ${lot.purchaseDate})`,
                                      })
                                    }
                                  >
                                    Excluir lote
                                  </Button>
                                </td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    </li>
                  ))}
                </ul>
              </section>
    );
  }

  return (
    <AppShell current="carteira" email={email} onLogout={onLogout}>
      <div className={styles.page}>
        <HiddenModuleNotice module="carteira" />
        <PageHeader
          eyebrow="Patrimônio próprio"
          title="Carteira"
          description="Acompanhe seus investimentos separadamente do orçamento mensal."
          actions={
            <div className={styles.headerActions}>
              <Button variant="primary" onClick={openStockDialog}>
                Cadastrar ação
              </Button>
              <Button variant="secondary" onClick={openCdbDialog}>
                Cadastrar CDB
              </Button>
              <Button variant="secondary" onClick={() => setProductDialog("treasury")}>
                Cadastrar Tesouro
              </Button>
              <Button variant="secondary" onClick={() => setProductDialog("savings")}>
                Cadastrar poupança
              </Button>
              <Button variant="secondary" onClick={() => setProductDialog("income")}>
                Cadastrar provento
              </Button>
              <Button variant="secondary" onClick={() => setProductDialog("import")}>
                Importar
              </Button>
            </div>
          }
        />

        {feedback && (
          <Notice tone="success" onClose={() => setFeedback(null)}>
            {feedback}
          </Notice>
        )}

        {loading && !summary && (
          <p className={styles.status} role="status">
            Carregando carteira…
          </p>
        )}

        {error && (
          <Notice tone="danger">
            {error}{" "}
            <Button variant="text" onClick={() => void loadSummary()}>
              Tentar novamente
            </Button>
          </Notice>
        )}

        {summary && !summary.complete && (
          <Notice tone="warning">
            <strong>Resumo parcial:</strong> uma ou mais posições ainda não têm cotação ou preço disponível. Elas não
            entram no valor atual.
          </Notice>
        )}

        {isEmpty && (
          <section className={styles.empty} aria-label="Carteira vazia">
            <h2>Ainda não há posições cadastradas</h2>
            <p>
              Comece registrando um lote de ação B3 ou um CDB (prefixado ou % do CDI). Os registros da carteira não criam lançamentos
              nas suas verbas mensais.
            </p>
            <div className={styles.emptyActions}>
              <Button variant="primary" onClick={openStockDialog}>
                Cadastrar ação
              </Button>
              <Button variant="secondary" onClick={openCdbDialog}>
                Cadastrar CDB
              </Button>
              <Button variant="secondary" onClick={() => setProductDialog("import")}>
                Importar
              </Button>
            </div>
          </section>
        )}

        {summary && !isEmpty && (() => {
          const quotedValue = (list: PortfolioStockPositionDTO[]) =>
            list.reduce((acc, p) => acc + Number(p.currentValue?.amount ?? p.acquisitionCost.amount), 0);
          // só proporções do gráfico: os valores exibidos vêm prontos da API
          const classes = [
            { tab: "STOCKS" as const, label: "Ações B3", tabLabel: "Ações B3", color: "var(--purpose-limit)",
              dot: styles.legendDotStocks, count: summary.stocks.length, value: quotedValue(summary.stocks) },
            { tab: "CDBS" as const, label: "Renda Fixa (CDB, LCI, LCA)", tabLabel: "CDBs", color: "var(--purpose-goal)",
              dot: styles.legendDotCdbs, count: summary.cdbs.length,
              value: summary.cdbs.reduce((acc, c) => acc + Number(c.estimatedValue.amount), 0) },
            { tab: "FIIS" as const, label: "FIIs", tabLabel: "FIIs", color: "var(--warning)",
              dot: styles.legendDotFiis, count: fiis.length, value: quotedValue(fiis) },
            { tab: "FIAGROS" as const, label: "Fiagros", tabLabel: "Fiagros", color: "var(--purpose-savings)",
              dot: styles.legendDotFiagros, count: fiagros.length, value: quotedValue(fiagros) },
            { tab: "TREASURY" as const, label: "Tesouro Direto", tabLabel: "Tesouro", color: "var(--success)",
              dot: styles.legendDotTreasury, count: treasuries.length,
              value: treasuries.reduce((acc, t) => acc + Number(t.currentValue?.amount ?? t.cost.amount), 0) },
            { tab: "SAVINGS" as const, label: "Poupança", tabLabel: "Poupança", color: "var(--text-muted)",
              dot: styles.legendDotSavings, count: savings.length,
              value: savings.reduce((acc, d) => acc + Number(d.balance.amount), 0) },
          ].filter((c) => c.count > 0);
          const allocTotal = classes.reduce((acc, c) => acc + c.value, 0);
          const shown = (tab: AssetTab) => assetTab === "ALL" || assetTab === tab;
          const showStocks = shown("STOCKS") && summary.stocks.length > 0;
          const showCdbs = shown("CDBS") && summary.cdbs.length > 0;
          let offset = 0;

          return (
          <>
            <div className={styles.heroGrid}>
              <section className={styles.totals} aria-label="Totais da carteira">
                <div className={styles.metric}>
                  <span className={styles.metricLabel}>Custo total</span>
                  <strong className={styles.metricValue}>{formatBRL(summary.totalCost.amount)}</strong>
                </div>
                <div className={styles.metric}>
                  <span className={styles.metricLabel}>
                    Valor atual {!summary.complete && <span className={styles.badge}>Parcial</span>}
                  </span>
                  <strong className={styles.metricValue}>{formatBRL(summary.totalCurrent.amount)}</strong>
                </div>
                <div className={styles.metric}>
                  <span className={styles.metricLabel}>Resultado (P&amp;L)</span>
                  <strong className={`${styles.metricValue} ${pnlToneClass(summary.totalPnl.amount)}`}>
                    {formatBRL(summary.totalPnl.amount)}
                  </strong>
                </div>
                {summary.totalNet && (
                  <div className={styles.metric}>
                    <span className={styles.metricLabel}>Líquido estimado</span>
                    <strong className={styles.metricValue}>{formatBRL(summary.totalNet.amount)}</strong>
                  </div>
                )}
                {summary.totalIncome && summary.totalIncome.amount !== "0.00" && (
                  <div className={styles.metric}>
                    <span className={styles.metricLabel}>Proventos recebidos</span>
                    <strong className={styles.metricValue}>{formatBRL(summary.totalIncome.amount)}</strong>
                  </div>
                )}
              </section>

              <section className={styles.allocationCard} aria-label="Alocação por classe">
                <svg className={styles.donutSvg} width="76" height="76" viewBox="0 0 36 36" aria-hidden="true">
                  <circle cx="18" cy="18" r="14" fill="none" stroke="var(--surface-muted)" strokeWidth="5" />
                  {allocTotal > 0 &&
                    classes.map((c) => {
                      const share = (c.value / allocTotal) * 87.96; // circunferência de r=14
                      const start = offset;
                      offset += share;
                      return (
                        <circle
                          key={c.tab}
                          cx="18"
                          cy="18"
                          r="14"
                          fill="none"
                          stroke={c.color}
                          strokeWidth="5"
                          strokeDasharray={`${share} ${87.96 - share}`}
                          strokeDashoffset={-start}
                          transform="rotate(-90 18 18)"
                        />
                      );
                    })}
                </svg>
                <div className={styles.allocationLegend}>
                  <strong>Alocação</strong>
                  {classes.map((c) => (
                    <span key={c.tab}>
                      <i className={c.dot} aria-hidden="true" /> {c.label}:{" "}
                      {allocTotal > 0 ? Math.round((c.value / allocTotal) * 100) : 0}%
                    </span>
                  ))}
                </div>
              </section>
            </div>

            <div className={styles.assetTabs} role="tablist" aria-label="Filtrar por classe de ativo">
              {[{ tab: "ALL" as const, tabLabel: "Tudo", count: classes.reduce((acc, c) => acc + c.count, 0) }, ...classes].map(
                (c) => (
                  <button
                    key={c.tab}
                    type="button"
                    role="tab"
                    className={styles.assetTab}
                    aria-selected={assetTab === c.tab}
                    onClick={() => setAssetTab(c.tab)}
                  >
                    {c.tabLabel} ({c.count})
                  </button>
                ),
              )}
            </div>

            {showStocks && quotedSection("acoes", "Ações", "ação", "ações", "STOCK", summary.stocks)}
            {shown("FIIS") && fiis.length > 0 && quotedSection("fiis", "FIIs", "cota", "cotas", "FII", fiis)}
            {shown("FIAGROS") && fiagros.length > 0 &&
              quotedSection("fiagros", "Fiagros", "cota", "cotas", "FIAGRO", fiagros)}

            {showCdbs && (
              <section className={styles.section} aria-labelledby="carteira-cdbs-heading">
                <div className={styles.sectionHeader}>
                  <h2 id="carteira-cdbs-heading">CDBs</h2>
                  <span className={styles.sectionNote}>Inclui LCI e LCA. Valor bruto estimado.</span>
                </div>
                {netNote}
                <ul className={styles.cardList}>
                  {summary.cdbs.map((cdb: PortfolioCdbPositionDTO, index: number) => (
                    <li key={cdb.id} className={styles.card}>
                      <div className={styles.cardTop}>
                        <div>
                          <p className={styles.ticker}>{cdb.product ?? "CDB"} #{index + 1}</p>
                          <p className={styles.meta}>
                            <span className={styles.badge}>Estimado</span> <span>{cdbIndexerLabel(cdb)}</span>
                          </p>
                        </div>
                        <Button
                          variant="text"
                          onClick={() =>
                            setDeleteTarget({
                              kind: "cdb",
                              id: cdb.id,
                              label: `o ${cdb.product ?? "CDB"} #${index + 1} (principal ${formatBRL(cdb.principal.amount)})`,
                            })
                          }
                        >
                          Excluir {cdb.product ?? "CDB"}
                        </Button>
                      </div>
                      <dl className={styles.kvGrid}>
                        <div className={styles.kv}>
                          <dt>Principal aplicado</dt>
                          <dd>{formatBRL(cdb.principal.amount)}</dd>
                        </div>
                        <div className={styles.kv}>
                          <dt>Valor estimado</dt>
                          <dd>{formatBRL(cdb.estimatedValue.amount)}</dd>
                        </div>
                        <div className={styles.kv}>
                          <dt>Resultado estimado</dt>
                          <dd className={pnlToneClass(cdb.pnl.amount)}>{formatBRL(cdb.pnl.amount)}</dd>
                        </div>
                        {netRows(cdb)}
                      </dl>
                    </li>
                  ))}
                </ul>
              </section>
            )}
            {shown("TREASURY") && treasuries.length > 0 && (
              <section className={styles.section} aria-labelledby="carteira-tesouro-heading">
                <div className={styles.sectionHeader}>
                  <h2 id="carteira-tesouro-heading">Tesouro Direto</h2>
                  <span className={styles.sectionNote}>Preço de resgate do Tesouro. Valores de estimativa.</span>
                </div>
                {netNote}
                <ul className={styles.cardList}>
                  {treasuries.map((bond) => {
                    const name = treasuryLabel(bond.type, bond.maturityDate);
                    return (
                      <li key={bond.id} className={styles.card}>
                        <div className={styles.cardTop}>
                          <div>
                            <p className={styles.ticker}>{name}</p>
                            <p className={styles.meta}>
                              {bond.quantity.replace(".", ",")} un. · comprado em {formatDateLabel(bond.purchaseDate)}
                              {bond.priceDate ? ` · Preço de ${formatDateLabel(bond.priceDate)}` : ""}
                            </p>
                          </div>
                          <Button
                            variant="text"
                            onClick={() => setDeleteTarget({ kind: "treasury", id: bond.id, label: `a posição ${name}` })}
                          >
                            Excluir título
                          </Button>
                        </div>
                        <dl className={styles.kvGrid}>
                          <div className={styles.kv}>
                            <dt>Custo</dt>
                            <dd>{formatBRL(bond.cost.amount)}</dd>
                          </div>
                          <div className={styles.kv}>
                            <dt>Valor atual</dt>
                            <dd>{bond.currentValue ? formatBRL(bond.currentValue.amount) : "Sem preço"}</dd>
                          </div>
                          <div className={styles.kv}>
                            <dt>Resultado</dt>
                            <dd className={bond.pnl ? pnlToneClass(bond.pnl.amount) : styles.muted}>
                              {bond.pnl ? formatBRL(bond.pnl.amount) : "Sem preço"}
                            </dd>
                          </div>
                          {netRows(bond)}
                        </dl>
                      </li>
                    );
                  })}
                </ul>
              </section>
            )}

            {shown("SAVINGS") && savings.length > 0 && (
              <section className={styles.section} aria-labelledby="carteira-poupanca-heading">
                <div className={styles.sectionHeader}>
                  <h2 id="carteira-poupanca-heading">Poupança</h2>
                  <span className={styles.sectionNote}>Saldo estimado, creditado no aniversário. Isenta de IR.</span>
                </div>
                {netNote}
                <ul className={styles.cardList}>
                  {savings.map((deposit) => (
                    <li key={deposit.id} className={styles.card}>
                      <div className={styles.cardTop}>
                        <p className={styles.meta}>Depósito em {formatDateLabel(deposit.depositDate)}</p>
                        <Button
                          variant="text"
                          onClick={() =>
                            setDeleteTarget({
                              kind: "savings",
                              id: deposit.id,
                              label: `o depósito de ${formatBRL(deposit.amount.amount)}`,
                            })
                          }
                        >
                          Excluir depósito
                        </Button>
                      </div>
                      <dl className={styles.kvGrid}>
                        <div className={styles.kv}>
                          <dt>Depositado</dt>
                          <dd>{formatBRL(deposit.amount.amount)}</dd>
                        </div>
                        <div className={styles.kv}>
                          <dt>Saldo</dt>
                          <dd>{formatBRL(deposit.balance.amount)}</dd>
                        </div>
                        {netRows(deposit)}
                      </dl>
                    </li>
                  ))}
                </ul>
              </section>
            )}
          </>
          );
        })()}

        {incomesError && <Notice tone="danger">Não foi possível carregar os proventos.</Notice>}
        {!incomes && !incomesError && (
          <p className={styles.status} role="status">
            Carregando proventos…
          </p>
        )}
        {incomes && (
          <section className={styles.section} aria-labelledby="carteira-proventos-heading">
            <div className={styles.sectionHeader}>
              <h2 id="carteira-proventos-heading">Proventos</h2>
              <span className={styles.sectionNote}>Lançados à mão. Imposto e líquido são estimativas.</span>
            </div>
            {incomes.length === 0 && <p className={styles.status}>Nenhum provento registrado.</p>}
            {incomes.some((income) => income.netAmount === null) && (
              <p className={styles.meta}>O líquido estimado não está disponível no seu plano.</p>
            )}
            <ul className={styles.cardList}>
              {incomes.map((income) => (
                <li key={income.id} className={styles.card}>
                  <div className={styles.cardTop}>
                    <div>
                      <p className={styles.ticker}>{income.ticker}</p>
                      <p className={styles.meta}>
                        {incomeTypeLabels[income.type]} · pago em {formatDateLabel(income.paymentDate)}
                      </p>
                    </div>
                    <Button
                      variant="text"
                      onClick={() =>
                        setDeleteTarget({ kind: "income", id: income.id, label: `o provento de ${income.ticker}` })
                      }
                    >
                      Excluir provento
                    </Button>
                  </div>
                  <dl className={styles.kvGrid}>
                    <div className={styles.kv}>
                      <dt>Bruto</dt>
                      <dd>{formatBRL(income.grossAmount.amount)}</dd>
                    </div>
                    {income.incomeTax && income.netAmount && (
                      <>
                        <div className={styles.kv}>
                          <dt>IR estimado</dt>
                          <dd>{formatBRL(income.incomeTax.amount)}</dd>
                        </div>
                        <div className={styles.kv}>
                          <dt>Líquido estimado</dt>
                          <dd>{formatBRL(income.netAmount.amount)}</dd>
                        </div>
                      </>
                    )}
                  </dl>
                </li>
              ))}
            </ul>
          </section>
        )}

        <Comparison api={api} />
        <Evolution api={api} />

        {productDialog === "treasury" && (
          <TreasuryDialog api={api} onClose={() => setProductDialog(null)} onSaved={productSaved} />
        )}
        {productDialog === "savings" && (
          <SavingsDialog api={api} onClose={() => setProductDialog(null)} onSaved={productSaved} />
        )}
        {productDialog === "income" && (
          <IncomeDialog api={api} onClose={() => setProductDialog(null)} onSaved={productSaved} />
        )}

        <ImportDialog
          api={api}
          open={productDialog === "import"}
          onClose={() => setProductDialog(null)}
          onSaved={productSaved}
        />

        <Dialog open={stockDialogOpen} onClose={() => setStockDialogOpen(false)} title="Cadastrar ação">
          <form className={styles.form} onSubmit={(event) => void submitStock(event)}>
            {stockError && <Notice tone="danger">{stockError}</Notice>}
            <Field id="stock-asset-type" label="Tipo do ativo">
              <select value={stockAssetType} onChange={(event) => setStockAssetType(event.target.value as AssetType)}>
                {assetTypeOptions}
              </select>
            </Field>
            <Field id="stock-ticker" label="Ticker B3" hint="Ex.: PETR4, VALE3, ITUB4">
              <input
                type="text"
                value={stockTicker}
                onChange={(event) => setStockTicker(event.target.value)}
                required
              />
            </Field>
            <Field id="stock-quantity" label="Quantidade">
              <input
                type="number"
                min="1"
                step="1"
                value={stockQuantity}
                onChange={(event) => setStockQuantity(event.target.value)}
                required
              />
            </Field>
            <Field id="stock-unit-price" label="Preço unitário (BRL)" hint="Use vírgula para centavos (ex.: 10,00).">
              <input
                type="text"
                inputMode="decimal"
                value={stockUnitPrice}
                placeholder="0,00"
                onChange={(event) => setStockUnitPrice(formatBRLInputMask(event.target.value))}
                required
              />
            </Field>
            <Field id="stock-purchase-date" label="Data de compra">
              <input
                type="date"
                value={stockPurchaseDate}
                onChange={(event) => setStockPurchaseDate(event.target.value)}
                required
              />
            </Field>
            <div className={styles.formActions}>
              <Button variant="secondary" onClick={() => setStockDialogOpen(false)} disabled={stockBusy}>
                Cancelar
              </Button>
              <Button type="submit" variant="primary" busy={stockBusy}>
                Salvar ação
              </Button>
            </div>
          </form>
        </Dialog>

        <Dialog open={cdbDialogOpen} onClose={() => setCdbDialogOpen(false)} title="Cadastrar CDB">
          <form className={styles.form} onSubmit={(event) => void submitCdb(event)}>
            {cdbError && <Notice tone="danger">{cdbError}</Notice>}
            <Field
              id="cdb-product"
              label="Produto"
              hint="Em LCI e LCA, a data de início vale como emissão e aplicação para o imposto."
            >
              <select value={cdbProduct} onChange={(event) => setCdbProduct(event.target.value as FixedIncomeProduct)}>
                <option value="CDB">CDB</option>
                <option value="LCI">LCI</option>
                <option value="LCA">LCA</option>
              </select>
            </Field>
            <Field id="cdb-principal" label="Valor aplicado (BRL)" hint="Use vírgula para centavos (ex.: 10.000,00).">
              <input
                type="text"
                inputMode="decimal"
                value={cdbPrincipal}
                placeholder="0,00"
                onChange={(event) => setCdbPrincipal(formatBRLInputMask(event.target.value))}
                required
              />
            </Field>
            <Field id="cdb-indexer" label="Indexador">
              <select value={cdbIndexer} onChange={(event) => setCdbIndexer(event.target.value as CdbIndexer)}>
                <option value="PREFIXED">Prefixado</option>
                <option value="CDI">% do CDI</option>
              </select>
            </Field>
            {cdbIndexer === "PREFIXED" ? (
              <Field
                id="cdb-annual-rate"
                label="Taxa anual (% a.a.)"
                hint="Informe em percentual (ex.: 12,50 para 12,50% ao ano)."
              >
                <input
                  type="text"
                  inputMode="decimal"
                  value={cdbAnnualRate}
                  placeholder="12,50"
                  onChange={(event) => setCdbAnnualRate(event.target.value)}
                  required
                />
              </Field>
            ) : (
              <Field
                id="cdb-cdi-percent"
                label="% do CDI"
                hint="Quanto o CDB rende do CDI (ex.: 110 para 110% do CDI). Início a partir de 01/01/2023."
              >
                <input
                  type="text"
                  inputMode="decimal"
                  value={cdbCdiPercent}
                  placeholder="110"
                  onChange={(event) => setCdbCdiPercent(event.target.value)}
                  required
                />
              </Field>
            )}
            <Field id="cdb-start-date" label="Data de início">
              <input
                type="date"
                value={cdbStartDate}
                onChange={(event) => setCdbStartDate(event.target.value)}
                required
              />
            </Field>
            <Field id="cdb-maturity-date" label="Data de vencimento">
              <input
                type="date"
                value={cdbMaturityDate}
                onChange={(event) => setCdbMaturityDate(event.target.value)}
                required
              />
            </Field>
            <div className={styles.formActions}>
              <Button variant="secondary" onClick={() => setCdbDialogOpen(false)} disabled={cdbBusy}>
                Cancelar
              </Button>
              <Button type="submit" variant="primary" busy={cdbBusy}>
                Salvar CDB
              </Button>
            </div>
          </form>
        </Dialog>

        <ConfirmDialog
          open={deleteTarget !== null}
          title="Excluir posição"
          message={
            deleteTarget
              ? `Tem certeza que deseja excluir ${deleteTarget.label}? Esta ação não pode ser desfeita.`
              : ""
          }
          confirmLabel="Excluir"
          onConfirm={() => void confirmDelete()}
          onCancel={() => setDeleteTarget(null)}
          busy={deleteBusy}
        />
      </div>
    </AppShell>
  );
}

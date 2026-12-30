"use client";

import { useCallback, useMemo, useState } from "react";
import Link from "next/link";
import { useSearchParams, useRouter } from "next/navigation";
import styles from "./Verbas.module.css";
import buttonStyles from "../ui/Button.module.css";
import { useEnvelopes } from "../../hooks/useEnvelopes";
import { useLedgerSummary } from "../../hooks/useLedgerSummary";
import { useLimitSpendingPace } from "../../hooks/useLimitSpendingPace";
import { contextChanger } from "../../lib/envelope-context";
import { useBusinessProfile } from "../../hooks/useBusinessProfile";
import { useOptionalModules } from "../../hooks/optional-modules";
import { ContextFilter, inContext, type ContextChoice } from "../ContextFilter/ContextFilter";
import { currentMonthSaoPaulo, formatMonthLabel, parseMonthParam } from "../../lib/dates";
import { formatBRL } from "../../lib/money";
import { archiveMessage, currencyOf, travelCurrency } from "../../lib/travel";
import { BalanceSummary } from "../BalanceSummary/BalanceSummary";
import { Dialog } from "../ui/Dialog";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import { useToast } from "../ui/ToastProvider";
import { PageHeader } from "../ui/PageHeader";
import { EnvelopeForm } from "../EnvelopeForm/EnvelopeForm";
import { ExpenseForm, overdraftNotice, type ExpenseResult } from "../ExpenseForm/ExpenseForm";
import { Glossary } from "../Glossary/Glossary";
import { TravelForm } from "../TravelForm/TravelForm";
import { PurposeSection } from "./PurposeSection";
import { TravelSection } from "./TravelSection";
import { VerbasFilters } from "./VerbasFilters";
import type { EnvelopeDTO } from "../../lib/api";
import { createApiClient } from "../../lib/api";
import { useAuth } from "../../auth/auth-context";
import { AppShell } from "../AppShell/AppShell";
import { PersistentAlerts } from "../PersistentAlerts/PersistentAlerts";
import { ParticipantsPanel } from "../ParticipantsPanel/ParticipantsPanel";
import { DependentEnvelopeView } from "../DependentEnvelopeView/DependentEnvelopeView";
import { SharedEnvelopeManagement } from "../SharedEnvelopeManagement/SharedEnvelopeManagement";
import { RecurringEntriesPanel } from "../RecurringEntriesPanel/RecurringEntriesPanel";

type PurposeFilter = "ALL" | "LIMIT" | "FIXED";
type SortKey = "progress" | "saldo" | "nome";

export function VerbasPage({ email, onLogout }: { email: string; onLogout(): void }) {
  const searchParams = useSearchParams();
  const router = useRouter();
  const { client, user } = useAuth();
  const { showToast } = useToast();

  const rawMonth = parseMonthParam(searchParams.get("month"));
  const month = rawMonth ?? currentMonthSaoPaulo();
  const monthLabel = formatMonthLabel(month);

  const {
    loading: envelopesLoading,
    busy: envelopesBusy,
    error: envelopesError,
    refresh: refreshEnvelopes,
  } = useEnvelopes(month);
  const {
    summary,
    loading: summaryLoading,
    busy: summaryBusy,
    error: summaryError,
    refresh: refreshSummary,
  } = useLedgerSummary(month);
  const { byEnvelopeId: paceById, refresh: refreshPace } = useLimitSpendingPace(month);

  const [purposeFilter, setPurposeFilter] = useState<PurposeFilter>("ALL");
  const [sharedOnly, setSharedOnly] = useState(false);
  const [query, setQuery] = useState("");
  const [sort, setSort] = useState<SortKey>("progress");
  const [showNewEnvelope, setShowNewEnvelope] = useState<null | "LIMIT" | "FIXED">(null);
  const [showNewTravel, setShowNewTravel] = useState(false);
  const [travelTarget, setTravelTarget] = useState<EnvelopeDTO | null>(null);
  const [showGlossary, setShowGlossary] = useState(false);
  const [expenseTarget, setExpenseTarget] = useState<EnvelopeDTO | null>(null);
  const [participantsTarget, setParticipantsTarget] = useState<EnvelopeDTO | null>(null);
  const [sharingTarget, setSharingTarget] = useState<EnvelopeDTO | null>(null);
  const [approvalsTarget, setApprovalsTarget] = useState<EnvelopeDTO | null>(null);
  const [recurringTarget, setRecurringTarget] = useState<EnvelopeDTO | null>(null);
  const [pendingArchive, setPendingArchive] = useState<EnvelopeDTO | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [alertsRefreshKey, setAlertsRefreshKey] = useState(0);
  const api = useMemo(() => createApiClient(client), [client]);

  const loading = envelopesLoading || summaryLoading;
  const busy = envelopesBusy || summaryBusy;
  const error = envelopesError || summaryError;

  const { profile } = useBusinessProfile();
  const { modules } = useOptionalModules();
  const [contextChoice, setContextChoice] = useState<ContextChoice>("ALL");
  const showContextFilter = Boolean(profile) && modules.business;
  const choice = showContextFilter ? contextChoice : "ALL";
  const inScope = inContext(summary?.envelopes ?? [], choice);
  const source = inScope.filter((envelope) => envelope.purpose === "LIMIT" || envelope.purpose === "FIXED");
  const allTravels = inScope.filter((envelope) => envelope.purpose === "TRAVEL");
  const isShared = (envelope: EnvelopeDTO) => envelope.role === "PARTICIPANT" || Boolean(envelope.shared);
  const sharedCount = source.filter(isShared).length + allTravels.filter(isShared).length;
  const travels = allTravels.filter((travel) => purposeFilter === "ALL"
    && (!sharedOnly || isShared(travel))
    && travel.name.toLowerCase().includes(query.trim().toLowerCase()));
  const base = sharedOnly ? source.filter(isShared) : source;
  // Sem filtro, os totais somados na tela seguem o modo do dono de cada verba, informado pela API.
  const countsInTotals = (envelope: EnvelopeDTO) => choice !== "ALL" || envelope.countsInPersonalBudget !== false;

  const counts = useMemo(() => {
    const c: Record<PurposeFilter, number> = { ALL: base.length, LIMIT: 0, FIXED: 0 };
    for (const e of base) c[e.purpose as PurposeFilter] = (c[e.purpose as PurposeFilter] ?? 0) + 1;
    return c;
  }, [base]);

  const negatives = useMemo(() => source.filter((e) => e.isNegative), [source]);

  const filteredSorted = useCallback((list: EnvelopeDTO[]) => {
    let out = [...list];
    if (query.trim()) {
      const q = query.trim().toLowerCase();
      out = out.filter((e) => e.name.toLowerCase().includes(q));
    }
    if (sort === "nome") out.sort((a, b) => a.name.localeCompare(b.name, "pt-BR"));
    else if (sort === "saldo") out.sort((a, b) => Number(b.available.amount) - Number(a.available.amount));
    else {
      out.sort((a, b) => {
        const pa = Number(a.baseAmount.amount) > 0 ? Number(a.available.amount) / Number(a.baseAmount.amount) : 1;
        const pb = Number(b.baseAmount.amount) > 0 ? Number(b.available.amount) / Number(b.baseAmount.amount) : 1;
        return pa - pb;
      });
    }
    return out;
  }, [query, sort]);

  const byPurpose = useMemo(() => {
    const map: Record<string, EnvelopeDTO[]> = { LIMIT: [], FIXED: [] };
    for (const e of filteredSorted(base)) map[e.purpose]?.push(e);
    return map as Record<"LIMIT" | "FIXED", EnvelopeDTO[]>;
  }, [base, filteredSorted]);

  const visiblePurposes: ("LIMIT" | "FIXED")[] =
    purposeFilter === "ALL" ? ["LIMIT", "FIXED"] : [purposeFilter];

  const distribution = useMemo(() => {
    const totals: Record<string, number> = { LIMIT: 0, FIXED: 0 };
    for (const e of source.filter(countsInTotals)) totals[e.purpose] += Number(e.baseAmount.amount);
    const total = totals.LIMIT + totals.FIXED;
    return { totals, total };
  }, [source]);

  function onMonthChange(e: React.ChangeEvent<HTMLInputElement>) {
    const v = e.target.value;
    const url = v ? `/verbas?month=${v}` : "/verbas";
    router.push(url);
  }

  async function confirmArchive() {
    if (!pendingArchive) return;
    const envelope = pendingArchive;
    setPendingArchive(null);
    try {
      await createApiClient(client).archiveEnvelope(envelope.id);
      setFeedback(`Verba "${envelope.name}" encerrada`);
      void refreshEnvelopes();
      void refreshSummary();
      void refreshPace();
    } catch {
      setFeedback("Não foi possível encerrar a verba");
    }
  }

  async function resetGoal(envelope: EnvelopeDTO) {
    await createApiClient(client).resetGoal(envelope.id);
    void refreshEnvelopes();
    void refreshSummary();
  }

  async function toggleWealthAllocation(envelope: EnvelopeDTO) {
    try {
      await createApiClient(client).updateEnvelope(envelope.id, {
        version: envelope.version,
        wealthAllocation: !envelope.wealthAllocation,
      });
      setFeedback(
        envelope.wealthAllocation
          ? `"${envelope.name}" voltou a contar como consumo`
          : `"${envelope.name}" marcada como alocação de patrimônio`,
      );
      void refreshEnvelopes();
      void refreshSummary();
      void refreshPace();
    } catch {
      setFeedback("Não foi possível atualizar a classificação da verba");
    }
  }

  function handleCreateSuccess() {
    setShowNewEnvelope(null);
    setFeedback("Verba criada com sucesso");
    void refreshEnvelopes();
    void refreshSummary();
    void refreshPace();
  }

  function handleTravelSuccess() {
    setFeedback(travelTarget ? "Viagem atualizada" : "Viagem criada com sucesso");
    setShowNewTravel(false);
    setTravelTarget(null);
    setAlertsRefreshKey((key) => key + 1);
    void refreshEnvelopes();
    void refreshSummary();
  }

  function handleExpenseSuccess(result: ExpenseResult) {
    const name = expenseTarget?.name ?? "verba";
    setExpenseTarget(null);
    const message = `Gasto registrado em "${name}"${overdraftNotice(result, expenseTarget ? currencyOf(expenseTarget) : "BRL", expenseTarget?.purpose === "TRAVEL")}`;
    setFeedback(message);
    showToast({
      message,
      action: {
        label: "Desfazer",
        onClick: () => {
          void createApiClient(client)
            .deleteHistoryEntry(result.entryId)
            .then(() => {
              setFeedback("Lançamento desfeito.");
              setAlertsRefreshKey((key) => key + 1);
              void refreshEnvelopes();
              void refreshSummary();
            })
            .catch(() => {
              setFeedback("Não foi possível desfazer o lançamento.");
            });
        },
      },
    });
    void refreshEnvelopes();
    void refreshSummary();
    void refreshPace();
    setAlertsRefreshKey((key) => key + 1);
  }

  function resetFilters() {
    setPurposeFilter("ALL");
    setQuery("");
  }

  const firstSpendable = source.find((env) => !env.archivedAt) ?? null;

  return (
    <AppShell
      current="envelopes"
      email={email}
      onLogout={onLogout}
      onQuickExpense={firstSpendable ? () => { setFeedback(null); setExpenseTarget(firstSpendable); } : undefined}
    >
        {feedback && (
          <Notice tone="success" onClose={() => setFeedback(null)}>{feedback}</Notice>
        )}

        <PersistentAlerts client={api} refreshKey={alertsRefreshKey} />

        <PageHeader
          eyebrow={monthLabel}
          title="Verbas"
          description={
            <>
              Organize limites e compromissos mensais. Metas de aporte e acumulação ficam na área Metas.{" "}
              <Button variant="text" onClick={() => setShowGlossary(true)}>Ver glossário de verbas</Button>
            </>
          }
          actions={
            <>
              <Link href="/verbas/dividir" className={`${buttonStyles.button} ${buttonStyles.secondary}`} style={{ textDecoration: "none" }}>
                Dividir minha renda
              </Link>
              <Button onClick={() => { setFeedback(null); setShowNewEnvelope("LIMIT"); }}>Nova verba</Button>
            </>
          }
        >
          <div className={styles.monthControl}>
            <label htmlFor="month-picker">Mês</label>
            <input id="month-picker" type="month" value={month} onChange={onMonthChange} />
            <span>
              {summary?.income ? `Renda ${formatBRL(summary.income.amount)}` : "Renda não configurada"}
            </span>
          </div>
        </PageHeader>

        {loading && (
          <div role="status" aria-busy="true" className={styles.loadingState}>
            <div className={styles.skeleton} />
            <div className={styles.skeleton} />
          </div>
        )}
        {error && (
          <Notice tone="danger">
            {error}{" "}
            <Button
              variant="text"
              onClick={() => {
                void refreshEnvelopes();
                void refreshSummary();
                void refreshPace();
              }}
            >
              Tentar novamente
            </Button>
          </Notice>
        )}

        {!loading && !error && (
          <div aria-busy={busy || undefined}>
            <BalanceSummary summary={summary} monthLabel={monthLabel} />

            {negatives.length > 0 && (
              <div className={styles.alertStrip} role="alert" aria-live="assertive">
                <span>
                  <strong>{negatives.length} verba(s) negativas:</strong> {negatives.map((n) => n.name).join(", ")} — saldo negativo gera alerta, não bloqueio. Registre um aporte ou ajuste o gasto.
                </span>
              </div>
            )}

            {showContextFilter && <ContextFilter active={contextChoice} onChange={setContextChoice} />}

            <VerbasFilters
              active={purposeFilter}
              onChangePurpose={setPurposeFilter}
              counts={counts}
              query={query}
              onQuery={setQuery}
              sort={sort}
              onSort={setSort}
              sharedOnly={sharedOnly}
              onSharedOnly={setSharedOnly}
              sharedCount={sharedCount}
            />

            <div className={styles.distribution} aria-label="Distribuição por natureza">
              {(["LIMIT", "FIXED"] as const).map((p) => {
                const val = distribution.totals[p];
                const pct = distribution.total > 0 ? Math.round((val / distribution.total) * 100) : 0;
                const label = p === "LIMIT" ? "Limite de gasto" : "Compromisso fixo";
                return (
                  <div key={p} className={styles.distributionCard}>
                    <h3>{label}</h3>
                    <strong>{val === 0 ? "—" : formatBRL(val.toFixed(2))}</strong> <span>{pct}% da alocação</span>
                    <div className={styles.distributionBar} aria-hidden="true">
                      <i data-purpose={p} style={{ width: `${pct}%` }} />
                    </div>
                    <span>{counts[p]} verba(s)</span>
                  </div>
                );
              })}
            </div>

            {sharedOnly && sharedCount === 0 ? (
              <div className={styles.emptyState} role="status">
                <p>Nenhuma verba compartilhada neste mês.</p>
                <p>Para compartilhar, abra o menu Mais do card da verba e depois Participantes.</p>
                <Button variant="secondary" onClick={() => setSharedOnly(false)}>Ver todas as verbas</Button>
                <Button variant="text" onClick={() => setShowGlossary(true)}>Ver glossário de verbas</Button>
              </div>
            ) : sharedOnly && travels.length === 0 && visiblePurposes.every((p) => byPurpose[p].length === 0) ? (
              <div className={styles.emptyState} role="status">
                <p>Nenhuma verba compartilhada corresponde aos filtros atuais.</p>
                <Button variant="secondary" onClick={resetFilters}>Limpar filtros</Button>
              </div>
            ) : (
            <div className={styles.purposeGrid}>
              {visiblePurposes.map((p) => (
                <PurposeSection
                  key={p}
                  purpose={p}
                  envelopes={byPurpose[p]}
                  countsInTotals={countsInTotals}
                  onChangeContext={contextChanger(client, profile, () =>
                    Promise.all([refreshEnvelopes(), refreshSummary(), refreshPace()]))}
                  paceById={paceById}
                  onRegisterExpense={(target) => { setFeedback(null); setExpenseTarget(target); }}
                  onManageParticipants={(target) => { setFeedback(null); setParticipantsTarget(target); }}
                    onManageSharing={(target) => setSharingTarget(target)}
                    onReviewApprovals={(target) => setApprovalsTarget(target)}
                  onManageRecurring={(target) => { setFeedback(null); setRecurringTarget(target); }}
                  onArchive={(target) => { setFeedback(null); setPendingArchive(target); }}
                  onToggleWealthAllocation={(target) => { setFeedback(null); void toggleWealthAllocation(target); }}
                  onResetGoal={resetGoal}
                  onCreate={(purpose) => { setFeedback(null); setShowNewEnvelope(purpose); }}
                />
              ))}
              {purposeFilter === "ALL" && (
                <TravelSection
                  travels={travels}
                  onCreate={() => { setFeedback(null); setShowNewTravel(true); }}
                  onEditTravel={(target) => { setFeedback(null); setTravelTarget(target); }}
                  onRegisterExpense={(target) => { setFeedback(null); setExpenseTarget(target); }}
                  onManageParticipants={(target) => { setFeedback(null); setParticipantsTarget(target); }}
                  onManageSharing={setSharingTarget}
                  onReviewApprovals={setApprovalsTarget}
                  onArchive={(target) => { setFeedback(null); setPendingArchive(target); }}
                  onChangeContext={contextChanger(client, profile, () => Promise.all([refreshEnvelopes(), refreshSummary()]))}
                />
              )}
            </div>
            )}

            {summary && (
              <div className={styles.unallocatedCard} data-negative={Number(summary.unallocated.amount) < 0 ? "true" : "false"}>
                <div>
                  <strong>Não alocado: {formatBRL(summary.unallocated.amount)}</strong>
                  <p>
                    Dinheiro da renda que ainda não foi para nenhuma verba. Acumula para o próximo mês se não usado.
                  </p>
                </div>
                <span>
                  Uso {Math.round(summary.usagePct)}% · Alocado {formatBRL(summary.allocated.amount)}
                </span>
              </div>
            )}

            <div className={styles.footerBar}>
              <span>
                <strong>Dica:</strong> toque em <em>Registrar gasto</em> no card da verba — saldo negativo não impede o lançamento, apenas alerta.
              </span>
              <Link href="/">
                Voltar à visão geral
              </Link>
            </div>
          </div>
        )}

        <Dialog open={!!showNewEnvelope} onClose={() => setShowNewEnvelope(null)} title="Nova verba">
          <EnvelopeForm
            initialPurpose={showNewEnvelope ?? "LIMIT"}
            allowedPurposes={["LIMIT", "FIXED"]}
            unallocatedAmount={summary?.unallocated.amount}
            onOpenGlossary={() => {
              setShowNewEnvelope(null);
              setShowGlossary(true);
            }}
            onSuccess={handleCreateSuccess}
            onCancel={() => setShowNewEnvelope(null)}
          />
        </Dialog>

        <Dialog
          open={showNewTravel || !!travelTarget}
          onClose={() => { setShowNewTravel(false); setTravelTarget(null); }}
          title={travelTarget ? `Editar ${travelTarget.name}` : "Nova viagem"}
        >
          {(showNewTravel || travelTarget) && (
            <TravelForm
              key={travelTarget?.id ?? "new"}
              travel={travelTarget ?? undefined}
              onSuccess={handleTravelSuccess}
              onCancel={() => { setShowNewTravel(false); setTravelTarget(null); }}
            />
          )}
        </Dialog>

        <Dialog open={showGlossary} onClose={() => setShowGlossary(false)} title="Glossário de verbas">
          <Glossary />
        </Dialog>

        <Dialog open={!!expenseTarget} onClose={() => setExpenseTarget(null)} title={expenseTarget ? `Registrar gasto em ${expenseTarget.name}` : "Registrar gasto"}>
          {expenseTarget && <ExpenseForm envelope={expenseTarget} onSuccess={handleExpenseSuccess} onCancel={() => setExpenseTarget(null)} />}
        </Dialog>

        <Dialog
          open={!!recurringTarget}
          onClose={() => setRecurringTarget(null)}
          title={recurringTarget ? `Recorrências de ${recurringTarget.name}` : "Recorrências"}
        >
          {recurringTarget && (
            <RecurringEntriesPanel client={api} envelope={recurringTarget} onClose={() => setRecurringTarget(null)} />
          )}
        </Dialog>
        <Dialog
          open={!!approvalsTarget}
          onClose={() => setApprovalsTarget(null)}
          title={approvalsTarget ? `${approvalsTarget.name}: aprovações` : "Aprovações"}
        >
          {approvalsTarget && user && (
            <SharedEnvelopeManagement client={api} envelopeId={approvalsTarget.id} isOwner currentUserId={user.id} view="approvals" />
          )}
        </Dialog>
        <Dialog
          open={!!sharingTarget}
          onClose={() => setSharingTarget(null)}
          title={sharingTarget ? `${sharingTarget.name}: compartilhamento` : "Compartilhamento"}
        >
          {sharingTarget && user && (sharingTarget.participantProfile === "DEPENDENT"
            ? <DependentEnvelopeView client={api} envelopeId={sharingTarget.id} envelopeName={sharingTarget.name} currency={currencyOf(sharingTarget)} />
            : <SharedEnvelopeManagement client={api} envelopeId={sharingTarget.id} isOwner={false} currentUserId={user.id}
                travelCurrency={travelCurrency(sharingTarget)} />)}
        </Dialog>
        <Dialog
          open={!!participantsTarget}
          onClose={() => setParticipantsTarget(null)}
          title={participantsTarget ? `Participantes de ${participantsTarget.name}` : "Participantes"}
        >
          {participantsTarget && (
            <ParticipantsPanel
              client={api}
              envelopeId={participantsTarget.id}
              envelopeName={participantsTarget.name}
              currentUserId={user?.id}
              travelCurrency={travelCurrency(participantsTarget)}
              onClose={() => setParticipantsTarget(null)}
            />
          )}
        </Dialog>

        <ConfirmDialog
          open={!!pendingArchive}
          title={pendingArchive ? `Encerrar ${pendingArchive.name}?` : "Encerrar verba?"}
          message={archiveMessage(pendingArchive)}
          confirmLabel="Encerrar"
          onConfirm={() => void confirmArchive()}
          onCancel={() => setPendingArchive(null)}
        />
    </AppShell>
  );
}

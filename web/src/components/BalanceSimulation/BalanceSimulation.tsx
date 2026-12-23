"use client";

import { useCallback, useEffect, useState } from "react";
import { useAuth } from "../../auth/auth-context";
import { ApiError, createApiClient, type EnvelopeDTO, type ProjectionDTO, type ProjectionRequest } from "../../lib/api";
import { formatMonthLabel } from "../../lib/dates";
import { formatBRL, formatBRLInputMask, maskToPlain } from "../../lib/money";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import page from "../VerbasPage/Verbas.module.css";
import styles from "./BalanceSimulation.module.css";

type State =
  | { kind: "loading" }
  | { kind: "noIncome" }
  | { kind: "error" }
  | { kind: "ready"; projection: ProjectionDTO };

const isNoIncome = (error: unknown) => error instanceof ApiError && error.code === "projection.income_required";

export function BalanceSimulation({ envelopes }: { envelopes: EnvelopeDTO[] }) {
  const { client } = useAuth();
  const [state, setState] = useState<State>({ kind: "loading" });
  const [cuts, setCuts] = useState<Record<string, string>>({});
  const [extras, setExtras] = useState<Record<string, string>>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const owned = envelopes.filter((envelope) => envelope.role === "OWNER" && !envelope.system);
  const cuttable = owned.filter((envelope) => envelope.purpose === "LIMIT" || envelope.purpose === "FIXED");
  const targets = owned.filter((envelope) => envelope.purpose === "SAVINGS_TARGET");

  const adjustments = (list: EnvelopeDTO[], masks: Record<string, string>) =>
    list
      .map((envelope) => ({ envelopeId: envelope.id, amount: maskToPlain(masks[envelope.id] ?? "") }))
      .filter((item) => item.amount && item.amount !== "0.00");

  const request = useCallback(
    (body: ProjectionRequest) => createApiClient(client).projectBalance(body),
    [client],
  );

  const load = useCallback(() => {
    request({}).then(
      (projection) => setState({ kind: "ready", projection }),
      (error) => setState({ kind: isNoIncome(error) ? "noIncome" : "error" }),
    );
  }, [request]);

  // Os dados das verbas mudaram (aporte, alvo, encerramento): a projeção atual volta a ser buscada.
  useEffect(() => {
    load();
  }, [load, envelopes]);

  async function simulate(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    setFailure(null);
    try {
      const projection = await request({
        cuts: adjustments(cuttable, cuts),
        extraContributions: adjustments(targets, extras),
      });
      setState({ kind: "ready", projection });
    } catch (error) {
      if (isNoIncome(error)) setState({ kind: "noIncome" });
      else setFailure(error instanceof ApiError && error.detail ? error.detail : "Não foi possível simular. Tente de novo.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={`${page.purposeSection} ${styles.simulation}`} aria-label="Simulação de cenários">
      <div className={page.sectionHeader}>
        <h2>E se?</h2>
        <p>Os valores são uma projeção com base nos dados de hoje; não são promessa nem recomendação financeira.</p>
      </div>
      <div className={styles.body}>
        {state.kind === "loading" && <p role="status">Carregando simulação…</p>}
        {state.kind === "noIncome" && <p role="status">Informe sua renda mensal para ver a projeção de saldo.</p>}
        {state.kind === "error" && (
          <Notice tone="danger">
            Não foi possível carregar a projeção.{" "}
            <Button variant="text" onClick={() => { setState({ kind: "loading" }); load(); }}>Tentar novamente</Button>
          </Notice>
        )}
        {state.kind === "ready" && (
          <>
            <form className={page.dialogForm} onSubmit={simulate}>
              {failure && <Notice tone="danger">{failure}</Notice>}
              {cuttable.map((envelope) => (
                <Field key={envelope.id} id={`cut-${envelope.id}`} label={`Corte mensal em ${envelope.name}`}>
                  <input
                    inputMode="decimal"
                    placeholder="0,00"
                    value={cuts[envelope.id] ?? ""}
                    onChange={(event) => setCuts({ ...cuts, [envelope.id]: formatBRLInputMask(event.target.value) })}
                  />
                </Field>
              ))}
              {targets.map((envelope) => (
                <Field key={envelope.id} id={`extra-${envelope.id}`} label={`Aporte adicional em ${envelope.name}`}>
                  <input
                    inputMode="decimal"
                    placeholder="0,00"
                    value={extras[envelope.id] ?? ""}
                    onChange={(event) => setExtras({ ...extras, [envelope.id]: formatBRLInputMask(event.target.value) })}
                  />
                </Field>
              ))}
              <div className={page.dialogFormActions}>
                <Button type="submit" busy={busy}>Simular</Button>
              </div>
            </form>
            <Comparison projection={state.projection} />
          </>
        )}
      </div>
    </section>
  );
}

function Comparison({ projection: { savedAmount, baseline, scenario } }: { projection: ProjectionDTO }) {
  const rows: [string, string, string][] = [
    ["Sobra mensal", formatBRL(baseline.monthlySurplus), formatBRL(scenario.monthlySurplus)],
    ["Livre após aportes", formatBRL(baseline.freeAfterContributions), formatBRL(scenario.freeAfterContributions)],
    ["Saldo em 12 meses", formatBRL(baseline.balance12), formatBRL(scenario.balance12)],
    ["Saldo em 24 meses", formatBRL(baseline.balance24), formatBRL(scenario.balance24)],
    ...baseline.goals.flatMap((goal): [string, string, string][] => {
      const simulated = scenario.goals.find((item) => item.envelopeId === goal.envelopeId) ?? goal;
      const reach = (month: string | null) => (month ? formatMonthLabel(month) : "sem previsão");
      return [
        [`Aporte mensal em ${goal.name}`, formatBRL(goal.monthlyContribution), formatBRL(simulated.monthlyContribution)],
        [`${goal.name} em 12 meses`, formatBRL(goal.balance12), formatBRL(simulated.balance12)],
        [`${goal.name} em 24 meses`, formatBRL(goal.balance24), formatBRL(simulated.balance24)],
        [`Previsão de ${goal.name}`, reach(goal.reachMonth), reach(simulated.reachMonth)],
      ];
    }),
  ];
  return (
    <table className={styles.table}>
      <caption>Guardado hoje nas metas: {formatBRL(savedAmount)}</caption>
      <thead>
        <tr><th scope="col">Item</th><th scope="col">Atual</th><th scope="col">Simulado</th></tr>
      </thead>
      <tbody>
        {rows.map(([label, current, simulated], index) => (
          <tr key={index}><th scope="row">{label}</th><td>{current}</td><td>{simulated}</td></tr>
        ))}
      </tbody>
    </table>
  );
}

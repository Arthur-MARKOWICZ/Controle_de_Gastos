"use client";

import type { ComponentProps } from "react";
import type { EnvelopeDTO } from "../../lib/api";
import { EnvelopeCard } from "../EnvelopeCard/EnvelopeCard";
import { Button } from "../ui/Button";
import styles from "./Verbas.module.css";

type Props = Omit<ComponentProps<typeof EnvelopeCard>, "envelope"> & {
  travels: EnvelopeDTO[];
  onCreate(): void;
};

/** Viagens têm seção própria e não entram nos totais em reais: cada uma pode ter a sua moeda (ADR-0056). */
export function TravelSection({ travels, onCreate, ...actions }: Props) {
  return (
    <section className={styles.purposeSection} aria-labelledby="titulo-viagens">
      <div className={styles.sectionHeader}>
        <h2 id="titulo-viagens">
          <i data-purpose="TRAVEL" aria-hidden="true" />
          Viagens
        </h2>
        <p>Gastos da viagem inteira, fora da renda do mês</p>
        <div className={styles.sectionTotals}>
          <Button variant="secondary" onClick={onCreate}>Nova viagem</Button>
        </div>
      </div>
      {travels.length === 0 ? (
        <div className={styles.emptyState} role="status">
          <p>Nenhuma viagem por aqui.</p>
        </div>
      ) : (
        <ul className={styles.envelopeList}>
          {travels.map((travel) => <EnvelopeCard key={travel.id} envelope={travel} {...actions} />)}
        </ul>
      )}
    </section>
  );
}

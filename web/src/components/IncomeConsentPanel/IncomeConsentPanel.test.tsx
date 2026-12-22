import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ApiClient } from "../../lib/api";
import { IncomeConsentPanel } from "./IncomeConsentPanel";

// Spec ui-web/shared-envelope-management: "Income consent is explicit and reversible".
afterEach(cleanup);

function clientWith() {
  return {
    updateIncomeConsent: vi.fn().mockImplementation(async (_id: string, body: unknown) => body),
  } as unknown as ApiClient;
}

const useBox = () => screen.getByLabelText(/Usar minha renda na divisão/) as HTMLInputElement;
const showBox = () => screen.getByLabelText(/Mostrar o valor da minha renda/) as HTMLInputElement;

describe("IncomeConsentPanel", () => {
  it("mostra duas opções independentes, desligadas por padrão, e o texto sobre inferência de renda", () => {
    render(<IncomeConsentPanel client={clientWith()} envelopeId="e1" />);

    expect(useBox().checked).toBe(false);
    expect(showBox().checked).toBe(false);
    expect(screen.getByText(/pode ser inferida/i)).toBeDefined();
  });

  it("exibição fica desabilitada enquanto o uso não for consentido", () => {
    render(<IncomeConsentPanel client={clientWith()} envelopeId="e1" />);
    expect(showBox().disabled).toBe(true);

    fireEvent.click(useBox());

    expect(showBox().disabled).toBe(false);
  });

  it("consentir o uso envia useInSplit=true e showAmount=false", async () => {
    const client = clientWith();
    render(<IncomeConsentPanel client={client} envelopeId="e1" />);

    fireEvent.click(useBox());

    await waitFor(() =>
      expect(client.updateIncomeConsent).toHaveBeenCalledWith("e1", { useInSplit: true, showAmount: false }),
    );
  });

  it("revogar o uso também revoga a exibição", async () => {
    const client = clientWith();
    render(<IncomeConsentPanel client={client} envelopeId="e1" initial={{ useInSplit: true, showAmount: true }} />);

    fireEvent.click(useBox());

    await waitFor(() =>
      expect(client.updateIncomeConsent).toHaveBeenCalledWith("e1", { useInSplit: false, showAmount: false }),
    );
  });
});

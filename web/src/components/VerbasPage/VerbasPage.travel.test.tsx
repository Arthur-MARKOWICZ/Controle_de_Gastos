import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError, type EnvelopeDTO } from "../../lib/api";
import { ToastProvider } from "../ui/ToastProvider";
import { VerbasPage } from "./VerbasPage";

// Specs ui-web/envelope-card ("Web travel form") e ui-web/shared-envelope-management ("Travel sharing hides income options").

const api = vi.hoisted(() => ({
  createEnvelope: vi.fn(), updateEnvelope: vi.fn(), archiveEnvelope: vi.fn(), listAlerts: vi.fn(),
  getBusinessProfile: vi.fn(), listParticipants: vi.fn(), getSharingRules: vi.fn(), updateSharingRules: vi.fn(),
  getIncomeConsent: vi.fn(), getSplit: vi.fn(), getSettlement: vi.fn(), listApprovals: vi.fn(),
}));
const ledger = vi.hoisted(() => ({ summary: null as unknown, loading: false, error: null, refresh: vi.fn() }));
const auth = vi.hoisted(() => ({ client: {}, user: { id: "me" }, state: "authenticated" }));

vi.mock("next/navigation", () => ({
  useSearchParams: () => ({ get: () => null }),
  useRouter: () => ({ push: vi.fn() }),
}));
vi.mock("../../auth/auth-context", () => ({ useAuth: () => auth }));
vi.mock("../../lib/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/api")>()),
  createApiClient: () => api,
}));
vi.mock("../../hooks/useEnvelopes", () => ({
  useEnvelopes: () => ({ envelopes: [], loading: false, error: null, refresh: vi.fn() }),
}));
vi.mock("../../hooks/useLedgerSummary", () => ({ useLedgerSummary: () => ledger }));
vi.mock("../../hooks/useLimitSpendingPace", () => ({
  useLimitSpendingPace: () => ({ byEnvelopeId: {}, refresh: vi.fn() }),
}));

const brl = (amount: string) => ({ amount, currency: "BRL" as const });
const eur = (amount: string) => ({ amount, currency: "EUR" as const });
const base = {
  ownerId: "me", role: "OWNER" as const, targetAmount: null, targetReachedAt: null, isNegative: false,
  wealthAllocation: false, createdAt: "2027-01-05T12:00:00Z", archivedAt: null, version: 3,
};
const market: EnvelopeDTO = {
  ...base, id: "market", name: "Mercado", purpose: "LIMIT", currency: "BRL", baseAmount: brl("400.00"), available: brl("240.00"),
};
const europe: EnvelopeDTO = {
  ...base, id: "trip", name: "Europa", purpose: "TRAVEL", currency: "EUR", baseAmount: eur("0.00"), available: eur("1300.00"),
  travel: {
    plannedAmount: eur("1500.00"), spentAmount: eur("200.00"), remainingAmount: eur("1300.00"), exceededAmount: eur("0.00"),
    startDate: "2027-01-20", endDate: "2027-02-05", currencyLocked: true,
  },
};
const unused: EnvelopeDTO = {
  ...europe,
  available: eur("1500.00"),
  travel: { ...europe.travel!, spentAmount: eur("0.00"), remainingAmount: eur("1500.00"), currencyLocked: false },
};

function show(...envelopes: EnvelopeDTO[]) {
  ledger.summary = {
    income: { ...brl("5000.00"), effectiveFrom: "2027-01", changedAt: "2027-01-01T00:00:00Z" },
    allocated: brl("400.00"), unallocated: brl("4600.00"), usagePct: 8, envelopes,
  };
  return render(<ToastProvider><VerbasPage email="pessoa@example.com" onLogout={vi.fn()} /></ToastProvider>);
}

const norm = (text: string | null) => (text ?? "").replace(/\s/g, " ");
const travelSection = () => screen.getByRole("heading", { level: 2, name: /Viagens/ }).closest("section")!;

function fill(form: HTMLElement, label: RegExp, value: string) {
  fireEvent.change(within(form).getByLabelText(label), { target: { value } });
}

function openCreateForm() {
  fireEvent.click(within(travelSection()).getByRole("button", { name: /(Criar|Nova) viagem/ }));
  return screen.getByRole("dialog", { name: /Nova viagem/ });
}

function openMenu(action: RegExp) {
  fireEvent.click(screen.getByLabelText("Mais ações de Europa"));
  fireEvent.click(screen.getByRole("menuitem", { name: action }));
}

function openEditForm() {
  openMenu(/Editar/);
  return screen.getByRole("dialog", { name: /Editar/ });
}

function submit(form: HTMLElement) {
  fireEvent.submit(within(form).getByLabelText(/^Nome/).closest("form")!);
}

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = vi.fn(function (this: HTMLDialogElement) {
    this.open = true;
  });
  HTMLDialogElement.prototype.close = vi.fn(function (this: HTMLDialogElement) {
    this.open = false;
  });
});

beforeEach(() => {
  Object.values(api).forEach((mock) => mock.mockReset());
  api.listAlerts.mockResolvedValue({ items: [] });
  api.getBusinessProfile.mockResolvedValue(null);
  api.createEnvelope.mockResolvedValue(europe);
  api.updateEnvelope.mockResolvedValue(europe);
  api.archiveEnvelope.mockResolvedValue(undefined);
  api.listParticipants.mockResolvedValue({
    items: [{ userId: "u2", email: "b@example.com", addedAt: "2027-01-06T00:00:00Z", profile: "MEMBER", approvalLimit: null, monthlyAllowance: null }],
  });
  api.getSharingRules.mockResolvedValue({ splitMode: "EQUAL", approvalThreshold: "100.00" });
  api.updateSharingRules.mockImplementation(async (_id: string, body: unknown) => body);
  api.getIncomeConsent.mockResolvedValue({ useInSplit: false, showAmount: false });
  api.getSplit.mockResolvedValue({ percentage: null, shares: [] });
  api.getSettlement.mockResolvedValue({ currency: "EUR", balances: [], transfers: [{ from: "u2", to: "me", amount: "50.00" }] });
  api.listApprovals.mockResolvedValue({ items: [] });
});

afterEach(cleanup);

describe("Verbas: seção Viagens", () => {
  it("lista a viagem na própria seção e fora dos totais em reais", () => {
    show(market, { ...europe, currency: "BRL", available: brl("1300.00") });

    expect(within(travelSection()).getByRole("heading", { level: 3, name: "Europa" })).toBeDefined();
    const limits = screen.getByRole("heading", { level: 2, name: /Limite de gasto/ }).closest("section")!;
    expect(norm(limits.textContent)).toContain("R$ 240,00");
    expect(within(limits).queryByText("Europa")).toBeNull();
    expect(norm(document.body.textContent)).not.toContain("R$ 1.540,00");
  });

  it("cria viagem só com o nome, em BRL, sem planejado nem datas", async () => {
    show(market);
    const form = openCreateForm();
    expect((within(form).getByLabelText(/^Moeda/) as HTMLSelectElement).value).toBe("BRL");
    expect(form.textContent).toMatch(/renda mensal/i);
    expect(form.textContent).toMatch(/primeiro gasto/i);

    fill(form, /^Nome/, "Bahia");
    submit(form);

    await waitFor(() => expect(api.createEnvelope).toHaveBeenCalledTimes(1));
    const body = api.createEnvelope.mock.calls[0][0];
    expect(body).toMatchObject({ name: "Bahia", purpose: "TRAVEL", currency: "BRL" });
    expect(body.baseAmount).toBeUndefined();
    expect(body.wealthAllocation ?? false).toBe(false);
    expect([body.plannedAmount, body.startDate, body.endDate].filter(Boolean)).toEqual([]);
    await waitFor(() => expect(screen.queryByRole("dialog", { name: /Nova viagem/ })).toBeNull());
    expect(ledger.refresh).toHaveBeenCalled();
  });

  it("cria viagem completa com o planejado na moeda escolhida", async () => {
    show(market);
    const form = openCreateForm();
    expect(within(form).getAllByRole("option").map((option) => (option as HTMLOptionElement).value)).toEqual(
      expect.arrayContaining(["BRL", "USD", "EUR", "GBP", "ARS", "UYU", "PEN", "COP", "MXN", "BOB", "CAD", "AUD", "CHF"]),
    );

    fill(form, /^Nome/, "Europa");
    fill(form, /^Moeda/, "EUR");
    fill(form, /planejado/i, "150000");
    fill(form, /início/i, "2027-01-20");
    fill(form, /fim/i, "2027-02-05");
    submit(form);

    await waitFor(() => expect(api.createEnvelope).toHaveBeenCalledWith(expect.objectContaining({
      name: "Europa", purpose: "TRAVEL", currency: "EUR", plannedAmount: eur("1500.00"),
      startDate: "2027-01-20", endDate: "2027-02-05",
    })));
  });

  it("recusa da API aparece no formulário e os dados digitados permanecem", async () => {
    api.createEnvelope.mockRejectedValue(new ApiError(400, "INVALID_REQUEST", "O fim não pode ser antes do início.", "Inválido"));
    show(market);
    const form = openCreateForm();
    fill(form, /^Nome/, "Europa");
    fill(form, /^Moeda/, "EUR");
    fill(form, /planejado/i, "150000");

    submit(form);

    expect((await within(form).findByRole("alert")).textContent).toContain("O fim não pode ser antes do início.");
    expect((within(form).getByLabelText(/^Nome/) as HTMLInputElement).value).toBe("Europa");
    expect((within(form).getByLabelText(/^Moeda/) as HTMLSelectElement).value).toBe("EUR");
    expect((within(form).getByLabelText(/planejado/i) as HTMLInputElement).value).toBe("1.500,00");
  });
});

describe("Verbas: edição de viagem", () => {
  it("com gastos, a moeda fica desabilitada com o motivo; esvaziar o planejado envia null", async () => {
    show(europe);
    const form = openEditForm();
    const currency = within(form).getByLabelText(/^Moeda/) as HTMLSelectElement;
    expect(currency.disabled).toBe(true);
    expect(currency.value).toBe("EUR");
    const reason = (currency.getAttribute("aria-describedby") ?? "").split(" ")
      .map((id) => document.getElementById(id)?.textContent).join(" ");
    expect(reason).toMatch(/gasto/i);

    fill(form, /planejado/i, "");
    submit(form);

    await waitFor(() => expect(api.updateEnvelope).toHaveBeenCalledWith("trip",
      expect.objectContaining({ version: 3, plannedAmount: null })));
  });

  it("na edição, repete que a viagem não usa a renda mensal", () => {
    show(europe);
    const form = openEditForm();
    expect(form.textContent).toMatch(/renda mensal/i);
  });

  it("só com gasto excluído ou pendente, a moeda vem travada pela API mesmo com total zero", async () => {
    show({ ...unused, travel: { ...unused.travel!, currencyLocked: true } });
    const form = openEditForm();

    expect((within(form).getByLabelText(/^Moeda/) as HTMLSelectElement).disabled).toBe(true);
    fill(form, /^Nome/, "Eurotrip");
    submit(form);

    await waitFor(() => expect(api.updateEnvelope).toHaveBeenCalled());
    expect(api.updateEnvelope.mock.calls[0][1]).not.toHaveProperty("currency");
  });

  it("fim antes do início aparece no campo e nada é enviado", () => {
    show(unused);
    const form = openEditForm();

    fill(form, /fim/i, "2027-01-19");
    submit(form);

    expect(within(form).getByLabelText(/fim/i).getAttribute("aria-invalid")).toBe("true");
    expect(api.updateEnvelope).not.toHaveBeenCalled();
  });

  it("sem gastos, trocar a moeda envia também o planejado na nova moeda", async () => {
    show(unused);
    const form = openEditForm();
    expect((within(form).getByLabelText(/^Moeda/) as HTMLSelectElement).disabled).toBe(false);

    fill(form, /^Moeda/, "GBP");
    fill(form, /planejado/i, "130000");
    submit(form);

    await waitFor(() => expect(api.updateEnvelope).toHaveBeenCalledWith("trip",
      expect.objectContaining({ version: 3, currency: "GBP", plannedAmount: { amount: "1300.00", currency: "GBP" } })));
  });

  it("409 CURRENCY_LOCKED aparece no campo da moeda e preserva o que foi digitado", async () => {
    // Um gasto pode chegar entre a leitura e o envio.
    api.updateEnvelope.mockRejectedValue(new ApiError(409, "CURRENCY_LOCKED", "A moeda não muda depois do primeiro gasto.", "Moeda travada"));
    show(unused);
    const form = openEditForm();
    fill(form, /^Nome/, "Eurotrip");
    fill(form, /^Moeda/, "GBP");

    submit(form);

    await waitFor(() => expect(within(form).getByLabelText(/^Moeda/).getAttribute("aria-invalid")).toBe("true"));
    expect(form.textContent).toContain("A moeda não muda depois do primeiro gasto.");
    expect((within(form).getByLabelText(/^Nome/) as HTMLInputElement).value).toBe("Eurotrip");
  });
});

describe("Verbas: compartilhamento de viagem", () => {
  it("dono vê partes iguais, limite na moeda da viagem e acerto da viagem inteira, sem opções de renda", async () => {
    show({ ...europe, shared: true });
    openMenu(/Participantes de Europa/);
    const dialog = screen.getByRole("dialog", { name: "Participantes de Europa" });

    expect(await within(dialog).findByText(/partes iguais/i)).toBeDefined();
    expect((await within(dialog).findByLabelText(/Limite de aprovação/) as HTMLInputElement).labels![0].textContent).toContain("€");
    expect(await within(dialog).findByText(/b@example.com deve €\s50,00 a Você/)).toBeDefined();
    expect(within(dialog).queryByText(/Proporcional/)).toBeNull();
    expect(within(dialog).queryByRole("region", { name: "Consentimento de renda" })).toBeNull();
    expect(within(dialog).queryByRole("region", { name: "Divisão do mês" })).toBeNull();
    expect(api.getIncomeConsent).not.toHaveBeenCalled();
    expect(api.getSplit).not.toHaveBeenCalled();
    expect(api.getSettlement.mock.calls[0].filter(Boolean)).toEqual(["trip"]);
  });

  it("dono salva o limite da viagem mantendo a divisão igualitária", async () => {
    show({ ...europe, shared: true });
    openMenu(/Participantes de Europa/);
    const dialog = screen.getByRole("dialog", { name: "Participantes de Europa" });

    fireEvent.change(await within(dialog).findByLabelText(/Limite de aprovação/), { target: { value: "150,00" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar regras" }));

    await waitFor(() => expect(api.updateSharingRules).toHaveBeenCalledWith("trip", { splitMode: "EQUAL", approvalThreshold: "150.00" }));
  });

  it("participante também não vê opções de renda e abre o acerto da viagem inteira", async () => {
    show({ ...europe, ownerId: "u2", role: "PARTICIPANT", participantProfile: "MEMBER", shared: true });
    openMenu(/Compartilhamento de Europa/);

    expect(await screen.findByText(/deve €\s50,00 a Você/)).toBeDefined();
    expect(screen.queryByRole("region", { name: "Consentimento de renda" })).toBeNull();
    expect(api.getSettlement.mock.calls[0].filter(Boolean)).toEqual(["trip"]);
  });

  it("encerrar viagem compartilhada avisa para conferir o acerto antes", async () => {
    show({ ...europe, shared: true });
    openMenu(/Encerrar Europa/);
    const dialog = screen.getByRole("dialog", { name: "Encerrar Europa?" });

    expect(dialog.textContent).toMatch(/acerto/i);
    expect(api.archiveEnvelope).not.toHaveBeenCalled();
    fireEvent.click(within(dialog).getByRole("button", { name: "Encerrar" }));
    await waitFor(() => expect(api.archiveEnvelope).toHaveBeenCalledWith("trip"));
  });

  it("encerrar viagem sem participantes não fala em acerto", () => {
    show(europe);
    openMenu(/Encerrar Europa/);

    expect(screen.getByRole("dialog", { name: "Encerrar Europa?" }).textContent).not.toMatch(/acerto/i);
  });
});

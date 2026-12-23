import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { EnvelopeForm } from "./EnvelopeForm";

const request = vi.hoisted(() => vi.fn());
const business = vi.hoisted(() => ({ profile: null as null | { type: "MEI"; budgetMode: "SEPARATE" } }));

vi.mock("../../auth/auth-context", () => ({ useAuth: () => ({ client: { request } }) }));
vi.mock("../../hooks/useBusinessProfile", () => ({
  useBusinessProfile: () => ({ profile: business.profile, loading: false }),
}));

afterEach(() => {
  cleanup();
  request.mockReset();
  business.profile = null;
});

describe("EnvelopeForm e o perfil de negócio", () => {
  it("sem perfil não há campo de contexto", () => {
    render(<EnvelopeForm onSuccess={vi.fn()} onCancel={vi.fn()} />);

    expect(screen.queryByLabelText("Contexto")).toBeNull();
  });

  it("com perfil envia o contexto escolhido", async () => {
    business.profile = { type: "MEI", budgetMode: "SEPARATE" };
    request.mockResolvedValue({ ok: true, status: 201, json: async () => ({ id: "e1" }) });
    render(<EnvelopeForm onSuccess={vi.fn()} onCancel={vi.fn()} />);

    expect((screen.getByLabelText("Contexto") as HTMLSelectElement).value).toBe("PERSONAL");
    fireEvent.change(screen.getByLabelText("Contexto"), { target: { value: "BUSINESS" } });
    fireEvent.change(screen.getByLabelText("Nome da verba"), { target: { value: "Estoque" } });
    fireEvent.change(screen.getByLabelText("Valor-base (BRL)"), { target: { value: "1000" } });
    fireEvent.click(screen.getByRole("button", { name: "Criar verba" }));

    await waitFor(() => expect(request).toHaveBeenCalled());
    expect(JSON.parse(request.mock.calls[0][1].body).context).toBe("BUSINESS");
  });
});

import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import axe from "axe-core";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AccountDeletionPanel } from "./AccountDeletionPanel";

const loginMethods = vi.fn();
const deleteAccount = vi.fn();
const startOAuthReauth = vi.fn();
const onDeleted = vi.fn();

vi.mock("../../auth/auth-context", () => ({
  useAuth: () => ({ client: { loginMethods } }),
}));
vi.mock("../../lib/api", () => ({
  createApiClient: () => ({ deleteAccount, startOAuthReauth }),
}));

beforeEach(() => {
  loginMethods.mockReset().mockResolvedValue({ hasPassword: true, linkedProviders: [] });
  deleteAccount.mockReset().mockResolvedValue(undefined);
  startOAuthReauth.mockReset().mockResolvedValue("https://accounts.example/reauth");
  onDeleted.mockReset();
  window.history.replaceState({}, "", "/configuracoes");
});

afterEach(() => {
  cleanup();
});

describe("AccountDeletionPanel", () => {
  it("mostra o aviso de irreversibilidade e de acertos antes de confirmar", async () => {
    render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.click(await screen.findByRole("button", { name: "Excluir minha conta" }));

    expect(screen.getByText(/irreversível/i)).toBeDefined();
    expect(screen.getByText(/verbas compartilhadas/i)).toBeDefined();
    expect(screen.getByRole("button", { name: "Excluir definitivamente" })).toHaveProperty("disabled", true);
  });

  it("não envia a exclusão sem a palavra EXCLUIR", async () => {
    render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.click(await screen.findByRole("button", { name: "Excluir minha conta" }));
    fireEvent.change(screen.getByLabelText("Digite EXCLUIR para confirmar"), { target: { value: "excluir" } });

    expect(screen.getByRole("button", { name: "Excluir definitivamente" })).toHaveProperty("disabled", true);
    expect(deleteAccount).not.toHaveBeenCalled();
  });

  it("exclui conta com senha e encerra a sessão local", async () => {
    render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.click(await screen.findByRole("button", { name: "Excluir minha conta" }));
    fireEvent.change(screen.getByLabelText("Digite EXCLUIR para confirmar"), { target: { value: "EXCLUIR" } });
    fireEvent.change(screen.getByLabelText("Senha atual"), { target: { value: "frase segura de teste" } });
    fireEvent.click(screen.getByRole("button", { name: "Excluir definitivamente" }));

    await waitFor(() => expect(deleteAccount).toHaveBeenCalledWith({ password: "frase segura de teste" }));
    expect(onDeleted).toHaveBeenCalled();
  });

  it("conta só social pede reautenticação e exclui com reauthToken", async () => {
    loginMethods.mockResolvedValue({ hasPassword: false, linkedProviders: ["google"] });
    window.history.replaceState({}, "", "/configuracoes?reauthToken=prova-social");
    render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.change(await screen.findByLabelText("Digite EXCLUIR para confirmar"), { target: { value: "EXCLUIR" } });
    fireEvent.click(screen.getByRole("button", { name: "Excluir definitivamente" }));

    await waitFor(() => expect(deleteAccount).toHaveBeenCalledWith({ reauthToken: "prova-social" }));
    expect(onDeleted).toHaveBeenCalled();
  });

  it("falha na exclusão mostra erro e não encerra a sessão", async () => {
    deleteAccount.mockRejectedValueOnce(new Error("401"));
    render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.click(await screen.findByRole("button", { name: "Excluir minha conta" }));
    fireEvent.change(screen.getByLabelText("Digite EXCLUIR para confirmar"), { target: { value: "EXCLUIR" } });
    fireEvent.change(screen.getByLabelText("Senha atual"), { target: { value: "errada" } });
    fireEvent.click(screen.getByRole("button", { name: "Excluir definitivamente" }));

    expect(await screen.findByText(/não foi possível excluir/i)).toBeDefined();
    expect(onDeleted).not.toHaveBeenCalled();
  });

  it("cancelar fecha o formulário sem excluir", async () => {
    render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.click(await screen.findByRole("button", { name: "Excluir minha conta" }));
    fireEvent.click(screen.getByRole("button", { name: "Cancelar" }));

    expect(screen.queryByLabelText("Digite EXCLUIR para confirmar")).toBeNull();
    expect(deleteAccount).not.toHaveBeenCalled();
  });

  it("não habilita a exclusão enquanto os métodos de login não carregam", async () => {
    loginMethods.mockReturnValue(new Promise(() => undefined));
    render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.click(screen.getByRole("button", { name: "Excluir minha conta" }));
    fireEvent.change(screen.getByLabelText("Digite EXCLUIR para confirmar"), { target: { value: "EXCLUIR" } });

    expect(screen.getByRole("button", { name: "Excluir definitivamente" })).toHaveProperty("disabled", true);
  });

  it("não habilita a exclusão com senha em branco", async () => {
    render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.click(await screen.findByRole("button", { name: "Excluir minha conta" }));
    fireEvent.change(screen.getByLabelText("Digite EXCLUIR para confirmar"), { target: { value: "EXCLUIR" } });

    expect(screen.getByRole("button", { name: "Excluir definitivamente" })).toHaveProperty("disabled", true);
  });

  it("falha com reauthToken limpa a prova e volta a oferecer o provedor", async () => {
    loginMethods.mockResolvedValue({ hasPassword: false, linkedProviders: ["google"] });
    deleteAccount.mockRejectedValueOnce(new Error("401"));
    window.history.replaceState({}, "", "/configuracoes?reauthToken=prova-expirada");
    render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.change(await screen.findByLabelText("Digite EXCLUIR para confirmar"), { target: { value: "EXCLUIR" } });
    fireEvent.click(screen.getByRole("button", { name: "Excluir definitivamente" }));

    expect(await screen.findByText(/não foi possível excluir/i)).toBeDefined();
    expect(screen.getByRole("button", { name: "Reautenticar com Google" })).toBeDefined();
    expect(screen.queryByText(/Reautenticação concluída/i)).toBeNull();
  });

  it("mostra feedback quando o callback devolve reauthError", async () => {
    loginMethods.mockResolvedValue({ hasPassword: false, linkedProviders: ["google"] });
    window.history.replaceState({}, "", "/configuracoes?reauthError=oauth_failed");
    render(<AccountDeletionPanel onDeleted={onDeleted} />);

    expect(await screen.findByText(/não foi possível reautenticar/i)).toBeDefined();
    expect(screen.getByLabelText("Digite EXCLUIR para confirmar")).toBeDefined();
  });

  it("não introduz violações estruturais de acessibilidade", async () => {
    const { container } = render(<AccountDeletionPanel onDeleted={onDeleted} />);
    fireEvent.click(await screen.findByRole("button", { name: "Excluir minha conta" }));
    const result = await axe.run(container, { rules: { "color-contrast": { enabled: false } } });
    expect(result.violations).toEqual([]);
  });
});

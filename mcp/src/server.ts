import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { z } from "zod";
import {
  ApiError,
  AuthRequiredError,
  ControleGastosApiClient,
  TemporaryApiError,
  type EnvelopePurpose,
  type ExtraIncome,
  type HistoryExpense,
  type Money,
} from "./api-client.js";

const moneySchema = z.object({
  amount: z
    .string()
    .regex(/^\d{1,17}\.\d{2}$/, "Use decimal string with exactly two places, e.g. 12.50")
    .describe("Valor monetário BRL com exatamente duas casas decimais"),
  currency: z.literal("BRL").default("BRL"),
});

const CURRENCIES = [
  "BRL", "USD", "EUR", "GBP", "ARS", "UYU", "PEN", "COP", "MXN", "BOB", "CAD", "AUD", "CHF",
] as const satisfies readonly Money["currency"][];

/** Valor de lançamento: a moeda é a da verba (ADR-0056). */
const entryMoneySchema = z.object({
  amount: moneySchema.shape.amount.describe("Valor na moeda da verba, com exatamente duas casas decimais"),
  currency: z.enum(CURRENCIES).optional().describe("Padrão: a moeda da verba. Não há conversão."),
});

const purposeSchema = z.enum([
  "LIMIT",
  "GOAL",
  "FIXED",
  "SAVINGS_TARGET",
  "ANNUAL_EXPENSE",
]);

const uuidSchema = z.string().uuid();

const monthSchema = z
  .string()
  .regex(/^\d{4}-(0[1-9]|1[0-2])$/, "Use YYYY-MM")
  .optional()
  .describe("Mês YYYY-MM; padrão = mês corrente na API");

const dateSchema = z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Use YYYY-MM-DD");

const pageSchema = z.number().int().min(0).optional();

const sizeSchema = z.number().int().min(1).max(100).default(20);

const CONFIRMATION_TIMEOUT_MS = 5 * 60_000;

const SUMMARY_URI = "controle-gastos://resumo-do-mes";

/** Recusa decidida pelo próprio MCP, antes de qualquer escrita. */
class ToolError extends Error {
  constructor(
    readonly code:
      | "ACTION_CANCELLED"
      | "CONFIRMATION_UNAVAILABLE"
      | "TARGET_NOT_FOUND"
      | "CURRENCY_MISMATCH"
      | "TRAVEL_NOT_SUPPORTED",
    message: string,
  ) {
    super(message);
  }
}

type CallContext = { signal: AbortSignal; requestId: string | number };

/**
 * Única porta de toda escrita. O app pergunta à pessoa; se não souber perguntar,
 * só a permissão ligada na tela web (e nunca um argumento do modelo) libera.
 */
async function confirmWrite(
  server: McpServer,
  client: ControleGastosApiClient,
  summary: string,
  { signal, requestId }: CallContext,
): Promise<void> {
  if (server.server.getClientCapabilities()?.elicitation?.form) {
    const answer = await server.server
      .elicitInput(
        {
          message: summary,
          requestedSchema: {
            type: "object",
            properties: { confirm: { type: "boolean", title: "Confirmar" } },
            required: ["confirm"],
          },
        },
        { timeout: CONFIRMATION_TIMEOUT_MS, signal, relatedRequestId: requestId },
      )
      .catch(() => undefined);
    if (answer?.action !== "accept" || answer.content?.confirm !== true) {
      throw new ToolError("ACTION_CANCELLED", "Ação cancelada: a pessoa não confirmou. Nada foi alterado.");
    }
  } else {
    await requirePermission(client);
  }
  assertNotAborted(signal);
}

/** O app desistiu da chamada: um aceite ou permissão que chega depois não grava. */
function assertNotAborted(signal: AbortSignal): void {
  if (signal.aborted) {
    throw new ToolError("ACTION_CANCELLED", "Ação cancelada: o app interrompeu a chamada. Nada foi alterado.");
  }
}

async function requirePermission(client: ControleGastosApiClient): Promise<void> {
  const allowed = await client.mayWriteUnconfirmed().catch((error: unknown) => {
    if (error instanceof AuthRequiredError) throw error;
    return false;
  });
  if (!allowed) {
    throw new ToolError(
      "CONFIRMATION_UNAVAILABLE",
      "Este app não pede confirmação, então nada foi alterado. Para liberar, a pessoa abre a tela Agentes de IA (/conta/agentes) no app web e liga “Permitir escrita e exclusão sem confirmação” neste agente.",
    );
  }
}

/**
 * Todo texto vindo de fora entra na pergunta por aqui: entre aspas e sem quebras de linha nem
 * controles bidirecionais, para não forjar nem reordenar o que a pessoa lê.
 */
function literal(value: unknown): string {
  return JSON.stringify((value as Money | null)?.amount ?? value ?? null).replace(
    /[\u2028\u2029\u202a-\u202e\u2066-\u2069]/g,
    (char) => `\\u${char.charCodeAt(0).toString(16)}`,
  );
}

/** Campos informados, para o resumo; com `current`, mostra o valor de antes. */
function describeFields(fields: Record<string, unknown>, current?: Record<string, unknown>): string {
  return Object.entries(fields)
    .filter(([, value]) => value !== undefined)
    .map(([key, value]) =>
      current ? `${key}: de ${literal(current[key])} para ${literal(value)}` : `${key}: ${literal(value)}`,
    )
    .join(", ");
}

function quoted(description: string | null | undefined): string {
  return description ? ` (${literal(description)})` : "";
}

/** Não há GET de um lançamento: procura no histórico do dia, página a página. */
async function findExpense(client: ControleGastosApiClient, id: string, date: string): Promise<HistoryExpense> {
  for (let page = 0; ; page++) {
    const result = (await client.listExpenses({ from: date, to: date, page, size: 100 })) as {
      items: HistoryExpense[];
      hasNext: boolean;
    };
    const found = result.items.find((item) => item.entry.id === id);
    if (found) return found;
    if (!result.hasNext) {
      throw new ToolError("TARGET_NOT_FOUND", `Gasto não encontrado em ${date}. Nada foi alterado.`);
    }
  }
}

type CurrentEnvelope = Record<string, unknown> & {
  name: string;
  currency?: Money["currency"];
  annualExpense?: Record<string, unknown>;
};

async function envelopeTarget(client: ControleGastosApiClient, id: string) {
  const { name, currency = "BRL" } = (await client.getEnvelope(id)) as CurrentEnvelope;
  return { name: literal(name), currency };
}

function withCurrency({ amount, currency }: Money): string {
  return `${amount} ${currency}`;
}

/** O valor informado, na moeda da verba; outra moeda é recusada antes de perguntar à pessoa. */
function inEnvelopeCurrency(amount: z.infer<typeof entryMoneySchema>, currency: Money["currency"]): Money {
  if (amount.currency && amount.currency !== currency) {
    throw new ToolError(
      "CURRENCY_MISMATCH",
      `A verba está em ${currency} e o valor veio em ${amount.currency}. Não há conversão entre moedas. Nada foi alterado.`,
    );
  }
  return { amount: amount.amount, currency };
}

/** Renda ainda não informada responde 404 e não impede a primeira definição. */
async function currentIncome(client: ControleGastosApiClient): Promise<string> {
  try {
    return ((await client.getIncome()) as { amount: string }).amount;
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) return "não informada";
    throw error;
  }
}

function textResult(data: unknown) {
  return {
    content: [{ type: "text" as const, text: JSON.stringify(data, null, 2) }],
  };
}

function errorResult(error: unknown) {
  if (error instanceof ToolError) {
    return {
      content: [{ type: "text" as const, text: JSON.stringify({ code: error.code, message: error.message }, null, 2) }],
      isError: true as const,
    };
  }
  if (error instanceof AuthRequiredError) {
    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify(
            {
              code: "AUTH_REQUIRED",
              message: error.message,
              action:
                "Chame a tool login sem argumentos para parear: ela devolve um código e um link que o usuário aprova na tela web. Alternativa no terminal: pnpm auth-pair.",
            },
            null,
            2,
          ),
        },
      ],
      isError: true as const,
    };
  }
  if (error instanceof TemporaryApiError) {
    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify({ code: "TEMPORARY_ERROR", message: error.message }, null, 2),
        },
      ],
      isError: true as const,
    };
  }
  if (error instanceof ApiError) {
    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify({ status: error.status, body: safeJson(error.body) }, null, 2),
        },
      ],
      isError: true as const,
    };
  }
  const message = error instanceof Error ? error.message : "Unknown error";
  return {
    content: [{ type: "text" as const, text: message }],
    isError: true as const,
  };
}

function safeJson(body: string): unknown {
  try {
    return JSON.parse(body) as unknown;
  } catch {
    return body;
  }
}

export const MCP_TOOL_NAMES = [
  "login",
  "verify_mfa",
  "logout",
  "auth_status",
  "get_user_email",
  "list_envelopes",
  "get_envelope",
  "create_envelope",
  "update_envelope",
  "list_expenses",
  "list_envelope_expenses",
  "get_ledger_summary",
  "register_expense",
  "update_expense",
  "delete_expense",
  "register_contribution",
  "update_income",
  "register_extra_income",
  "delete_extra_income",
  "get_period_summary",
  "get_timeline",
  "get_expense_suggestions",
  "list_recurring_entries",
  "list_pending_recurring",
  "list_subscriptions",
  "get_income",
  "list_extra_income",
  "get_investment_summary",
  "list_alerts",
] as const;

export function createMcpServer(client: ControleGastosApiClient): McpServer {
  const server = new McpServer({
    name: "controle-gastos",
    version: "0.1.0",
  });

  server.registerTool(
    "login",
    {
      title: "Entrar na API",
      description:
        "Sem argumentos, inicia o pareamento: devolve só um código e um link que o usuário aprova na tela web (recomendado; a senha não passa pelo chat). Com e-mail e senha, autentica direto (evite). Não devolve tokens. Se mfaRequired, chame verify_mfa.",
      inputSchema: {
        email: z.string().email().optional(),
        password: z.string().min(1).optional(),
      },
    },
    async ({ email, password }) => {
      try {
        if (email && password) {
          return textResult(await client.login(email, password));
        }
        if (email || password) {
          return errorResult(new Error("Informe e-mail e senha juntos, ou nenhum dos dois para parear."));
        }
        const attempt = await client.beginPairing();
        // A espera segue em segundo plano neste processo, que guarda o segredo de dispositivo.
        void attempt.wait().catch(() => undefined);
        return textResult({
          pairing: "PENDING",
          userCode: attempt.userCode,
          approvalUrl: attempt.approvalUrl,
          expiresIn: attempt.expiresIn,
          message:
            "Peça ao usuário para abrir o link, conferir o código e autorizar. Depois chame auth_status para confirmar a conexão.",
        });
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  server.registerTool(
    "verify_mfa",
    {
      title: "Confirmar MFA",
      description:
        "Conclui o login quando login retornou mfaRequired. Informe challengeId e o código TOTP.",
      inputSchema: {
        challengeId: z.string().min(1).max(512),
        code: z.string().min(1).max(10),
      },
    },
    async ({ challengeId, code }) => {
      try {
        return textResult(await client.verifyMfa(challengeId, code));
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  server.registerTool(
    "logout",
    {
      title: "Sair",
      description: "Revoga a sessão na API (se possível) e apaga a sessão local do MCP.",
      inputSchema: {},
    },
    async () => {
      try {
        await client.logout();
        return textResult({ loggedOut: true });
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  server.registerTool(
    "auth_status",
    {
      title: "Status da sessão",
      description: "Indica se há sessão local salva (sem expor tokens).",
      inputSchema: {},
    },
    async () => textResult(client.authStatus()),
  );

  server.registerTool(
    "get_user_email",
    {
      title: "Consultar e-mail do usuário",
      description:
        "Retorna somente o e-mail da conta autenticada. Não expõe id, verificação nem datas do perfil.",
      inputSchema: {},
    },
    async () => {
      try {
        return textResult(await client.getUserEmail());
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  server.registerTool(
    "list_envelopes",
    {
      title: "Listar verbas",
      description:
        "Lista verbas visíveis. Para saldo real do mês use get_ledger_summary.",
      inputSchema: {
        month: monthSchema,
      },
    },
    async ({ month }) => {
      try {
        return textResult(await client.listEnvelopes(month));
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  server.registerTool(
    "get_envelope",
    {
      title: "Detalhar verba",
      description: "Detalha uma verba pelo id. Saldo autoritativo: get_ledger_summary.",
      inputSchema: {
        id: uuidSchema.describe("UUID da verba"),
      },
    },
    async ({ id }) => {
      try {
        return textResult(await client.getEnvelope(id));
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  server.registerTool(
    "create_envelope",
    {
      title: "Criar verba",
      description:
        "Cria verba, menos viagem (TRAVEL), que só é criada na web ou no Android. Para ANNUAL_EXPENSE informe annualAmount, dueMonth, dueDay e fundingMode; baseAmount pode ser 0.00. Para SAVINGS_TARGET informe targetAmount.",
      inputSchema: {
        name: z.string().min(1).max(80),
        purpose: z.enum([...purposeSchema.options, "TRAVEL"]),
        baseAmount: moneySchema,
        targetAmount: moneySchema.optional(),
        annualAmount: moneySchema.optional(),
        dueMonth: z.number().int().min(1).max(12).optional(),
        dueDay: z.number().int().min(1).max(31).optional(),
        fundingMode: z.enum(["MONTHLY", "ONE_TIME"]).optional(),
        wealthAllocation: z.boolean().optional().describe(
          "Quando true, saídas contam como alocação de patrimônio no resumo",
        ),
      },
    },
    async (input, extra) => {
      try {
        if (input.purpose === "TRAVEL") {
          throw new ToolError(
            "TRAVEL_NOT_SUPPORTED",
            "Viagens não são criadas por aqui. A pessoa pode criar na web, em Verbas, ou no app Android. Nada foi alterado.",
          );
        }
        await confirmWrite(server, client, `Criar verba: ${describeFields(input)}`, extra);
        return textResult(
          await client.createEnvelope({
            name: input.name,
            purpose: input.purpose as EnvelopePurpose,
            baseAmount: input.baseAmount,
            targetAmount: input.targetAmount,
            annualAmount: input.annualAmount,
            dueMonth: input.dueMonth,
            dueDay: input.dueDay,
            fundingMode: input.fundingMode,
            wealthAllocation: input.wealthAllocation,
          }),
        );
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  server.registerTool(
    "update_envelope",
    {
      title: "Editar verba",
      description:
        "Atualiza verba (somente owner). version é obrigatória (lock otimista do GET).",
      inputSchema: {
        id: uuidSchema.describe("UUID da verba"),
        version: z.number().int().min(0),
        name: z.string().min(1).max(80).optional(),
        purpose: purposeSchema.optional(),
        baseAmount: moneySchema.optional(),
        targetAmount: moneySchema.optional(),
        annualAmount: moneySchema.optional(),
        dueMonth: z.number().int().min(1).max(12).optional(),
        dueDay: z.number().int().min(1).max(31).optional(),
        fundingMode: z.enum(["MONTHLY", "ONE_TIME"]).optional(),
        wealthAllocation: z.boolean().optional(),
      },
    },
    async (input, extra) => {
      try {
        const { id, ...body } = input;
        const { version: _version, ...changes } = body;
        const current = (await client.getEnvelope(id)) as CurrentEnvelope;
        // Os dados de gasto anual vêm aninhados na API; a edição os recebe soltos.
        const summary = `Editar verba ${literal(current.name)}: ${describeFields(changes, { ...current, ...current.annualExpense })}`;
        await confirmWrite(server, client, summary, extra);
        return textResult(
          await client.updateEnvelope(id, {
            version: body.version,
            name: body.name,
            purpose: body.purpose as EnvelopePurpose | undefined,
            baseAmount: body.baseAmount,
            targetAmount: body.targetAmount,
            annualAmount: body.annualAmount,
            dueMonth: body.dueMonth,
            dueDay: body.dueDay,
            fundingMode: body.fundingMode,
            wealthAllocation: body.wealthAllocation,
          }),
        );
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  server.registerTool(
    "list_envelope_expenses",
    {
      title: "Listar gastos de uma verba",
      description: "Lista lançamentos de gasto (EXPENSE) de uma verba.",
      inputSchema: {
        envelopeId: uuidSchema,
        month: monthSchema,
        page: pageSchema,
        size: sizeSchema,
      },
    },
    async (input) => {
      try {
        return textResult(
          await client.listEnvelopeEntries(input.envelopeId, {
            month: input.month,
            page: input.page,
            size: input.size,
          }),
        );
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  server.registerTool(
    "get_ledger_summary",
    {
      title: "Resumo financeiro do mês",
      description:
        "Saldo autoritativo das verbas no mês (available/isNegative reais). Em viagem (TRAVEL), veja travel e currency: o total é da viagem inteira, na moeda dela.",
      inputSchema: {
        month: monthSchema,
      },
    },
    async ({ month }) => {
      try {
        return textResult(await client.getLedgerSummary(month));
      } catch (error) {
        return errorResult(error);
      }
    },
  );

  const tool = <S extends z.ZodRawShape>(
    name: (typeof MCP_TOOL_NAMES)[number],
    title: string,
    description: string,
    inputSchema: S,
    run: (input: z.objectOutputType<S, z.ZodTypeAny>, context: CallContext) => Promise<unknown>,
  ) => {
    const handler = async (input: z.objectOutputType<S, z.ZodTypeAny>, context: CallContext) => {
      try {
        return textResult(await run(input, context));
      } catch (error) {
        return errorResult(error);
      }
    };
    // O tipo condicional do SDK não resolve com o shape genérico.
    server.registerTool(name, { title, description, inputSchema: inputSchema as z.ZodRawShape }, handler as never);
  };

  const entryShape = {
    envelopeId: uuidSchema,
    amount: entryMoneySchema,
    occurredAt: dateSchema.describe("Data do lançamento YYYY-MM-DD"),
    description: z.string().max(140).optional(),
  };

  for (const [name, kind, noun, register] of [
    ["register_expense", "EXPENSE", "gasto", client.registerExpense.bind(client)],
    ["register_contribution", "CONTRIBUTION", "aporte", client.registerContribution.bind(client)],
  ] as const) {
    tool(
      name,
      `Registrar ${noun}`,
      `Registra um ${noun} (${kind}) em uma verba, após a confirmação da pessoa.`,
      entryShape,
      async ({ envelopeId, ...entry }, context) => {
        const target = await envelopeTarget(client, envelopeId);
        const amount = inEnvelopeCurrency(entry.amount, target.currency);
        const summary = `Registrar ${noun} de ${withCurrency(amount)} em ${target.name}, ${entry.occurredAt}${quoted(entry.description)}`;
        await confirmWrite(server, client, summary, context);
        return register(envelopeId, { ...entry, amount });
      },
    );
  }

  const targetShape = {
    id: uuidSchema.describe("UUID do gasto"),
    occurredAt: dateSchema.describe("Data atual do gasto YYYY-MM-DD (não é alterada)"),
  };

  tool(
    "update_expense",
    "Editar gasto",
    "Altera valor, verba ou descrição de um gasto, após a confirmação da pessoa. O que não for informado é mantido.",
    {
      ...targetShape,
      envelopeId: uuidSchema.optional().describe("Nova verba"),
      amount: entryMoneySchema.optional(),
      description: z.string().max(140).optional(),
    },
    async (input, context) => {
      const { entry, envelopeName: current } = await findExpense(client, input.id, input.occurredAt);
      const from = { name: literal(current), currency: entry.amount.currency };
      const envelopeId = input.envelopeId ?? entry.envelopeId;
      const target = envelopeId === entry.envelopeId ? from : await envelopeTarget(client, envelopeId);
      // Sem valor novo, confere o atual: mover entre verbas de moedas diferentes também é recusado.
      inEnvelopeCurrency(entry.amount, target.currency);
      const next = {
        envelopeId,
        amount: inEnvelopeCurrency(input.amount ?? entry.amount, target.currency),
        description: input.description ?? entry.description ?? null,
      };
      const summary = `Editar gasto de ${withCurrency(entry.amount)} em ${from.name}, ${entry.occurredAt}${quoted(entry.description)}. Fica ${withCurrency(next.amount)} em ${target.name}${quoted(next.description)}`;
      await confirmWrite(server, client, summary, context);
      // A API substitui os três campos: o que foi preenchido antes da pergunta pode ter envelhecido.
      const { entry: latest } = await findExpense(client, input.id, input.occurredAt);
      if (
        latest.amount.amount !== entry.amount.amount ||
        latest.description !== entry.description ||
        latest.envelopeId !== entry.envelopeId
      ) {
        throw new ToolError(
          "ACTION_CANCELLED",
          "Ação cancelada: o gasto mudou enquanto a confirmação era pedida. Nada foi alterado; consulte e tente de novo.",
        );
      }
      assertNotAborted(context.signal);
      return client.editExpense(input.id, next);
    },
  );

  tool(
    "delete_expense",
    "Excluir gasto",
    "Exclui um gasto, após a confirmação da pessoa.",
    targetShape,
    async ({ id, occurredAt }, context) => {
      const { entry, envelopeName: name } = await findExpense(client, id, occurredAt);
      const summary = `Excluir gasto de ${withCurrency(entry.amount)} em ${literal(name)}, ${entry.occurredAt}${quoted(entry.description)}`;
      await confirmWrite(server, client, summary, context);
      await client.deleteExpense(id);
      return { deleted: true };
    },
  );

  tool(
    "update_income",
    "Alterar renda mensal",
    "Define a renda mensal a partir do mês corrente, após a confirmação da pessoa.",
    { amount: moneySchema },
    async ({ amount }, context) => {
      const summary = `Alterar a renda mensal de ${await currentIncome(client)} para ${amount.amount}`;
      await confirmWrite(server, client, summary, context);
      return client.changeIncome(amount.amount);
    },
  );

  tool(
    "register_extra_income",
    "Registrar renda extra",
    "Registra uma renda avulsa (13º, férias, freela), após a confirmação da pessoa.",
    { amount: moneySchema, description: z.string().min(1).max(140), date: dateSchema },
    async ({ amount, description, date }, context) => {
      const summary = `Registrar renda extra de ${amount.amount}, ${date}${quoted(description)}`;
      await confirmWrite(server, client, summary, context);
      return client.registerExtraIncome({ amount: amount.amount, description, date });
    },
  );

  tool(
    "delete_extra_income",
    "Excluir renda extra",
    "Exclui uma renda extra, após a confirmação da pessoa.",
    { id: uuidSchema, month: monthSchema.unwrap().describe("Mês YYYY-MM em que a renda extra está") },
    async ({ id, month }, context) => {
      const { entries } = (await client.listExtraIncome(month)) as { entries: ExtraIncome[] };
      const found = entries.find((entry) => entry.id === id);
      if (!found) {
        throw new ToolError("TARGET_NOT_FOUND", `Renda extra não encontrada em ${month}. Nada foi alterado.`);
      }
      const summary = `Excluir renda extra de ${found.amount}, ${found.date}${quoted(found.description)}`;
      await confirmWrite(server, client, summary, context);
      await client.deleteExtraIncome(id);
      return { deleted: true };
    },
  );

  const period = { from: dateSchema, to: dateSchema };

  tool(
    "list_expenses",
    "Listar gastos",
    "Gastos no intervalo [from, to], filtrados por texto e verba. matchedTotal soma tudo que casa com o filtro em BRL, não só a página; outras moedas vêm em foreignTotals, um subtotal por moeda, sem conversão; hasNext indica mais itens.",
    { ...period, q: z.string().optional(), envelopeId: uuidSchema.optional(), page: pageSchema, size: sizeSchema },
    (input) => client.listExpenses(input),
  );
  tool("get_period_summary", "Resumo do período", "Totais em BRL por mês e por finalidade no intervalo. Gastos em outras moedas vêm em foreignTotals; não some moedas.", period, (input) =>
    client.getPeriodSummary(input),
  );
  tool(
    "get_timeline",
    "Linha do tempo",
    "Eventos financeiros do intervalo, cada um na sua moeda. Totais em BRL; outras moedas em totals.foreignExpenses. Para a próxima página, repita com cursor = nextCursor.",
    { ...period, types: z.string().optional(), q: z.string().optional(), cursor: z.string().optional(), size: sizeSchema },
    (input) => client.getTimeline(input),
  );
  tool("get_expense_suggestions", "Sugestões de gasto", "Verbas e valores sugeridos para lançar.", {}, () =>
    client.getExpenseSuggestions(),
  );
  tool(
    "list_recurring_entries",
    "Recorrências da verba",
    "Lançamentos recorrentes de uma verba.",
    { envelopeId: uuidSchema },
    ({ envelopeId }) => client.listRecurringEntries(envelopeId),
  );
  tool("list_pending_recurring", "Ocorrências pendentes", "Recorrências aguardando confirmação.", {}, () =>
    client.listPendingRecurring(),
  );
  tool("list_subscriptions", "Assinaturas", "Assinaturas e total mensal.", {}, () => client.listSubscriptions());
  tool("get_income", "Renda mensal", "Renda mensal vigente no mês.", { month: monthSchema }, ({ month }) =>
    client.getIncome(month),
  );
  tool("list_extra_income", "Renda extra", "Rendas avulsas do mês e o total.", { month: monthSchema }, ({ month }) =>
    client.listExtraIncome(month),
  );
  tool("get_investment_summary", "Carteira", "Resumo dos investimentos.", {}, () => client.getInvestmentSummary());
  tool("list_alerts", "Alertas", "Alertas ativos.", {}, () => client.listAlerts());

  server.registerResource(
    "resumo-do-mes",
    SUMMARY_URI,
    { title: "Resumo do mês", description: "Saldos autoritativos das verbas no mês corrente.", mimeType: "application/json" },
    async (uri) => {
      try {
        const summary = await client.getLedgerSummary();
        return { contents: [{ uri: uri.href, mimeType: "application/json", text: JSON.stringify(summary) }] };
      } catch (error) {
        if (error instanceof AuthRequiredError) throw new Error(`AUTH_REQUIRED: ${error.message}`);
        throw error;
      }
    },
  );

  for (const [name, description, text] of [
    [
      "resumo-mensal",
      "Resumo mensal: o que foi gasto, o que sobra e onde está apertado.",
      "Faça o resumo do meu mês. Consulte get_ledger_summary e get_period_summary e diga o total gasto, o saldo de cada verba e quais estão perto do limite ou negativas. Apenas consulte: não altere nada.",
    ],
    [
      "onde-posso-cortar",
      "Onde posso cortar: maiores gastos, assinaturas e verbas estouradas.",
      "Onde posso cortar gastos? Consulte get_ledger_summary, list_expenses, get_period_summary e list_subscriptions dos últimos três meses e aponte os maiores gastos e as opções de corte, com os valores. Apenas consulte: não altere nada.",
    ],
  ] as const) {
    server.registerPrompt(name, { description }, () => ({
      messages: [{ role: "user" as const, content: { type: "text" as const, text } }],
    }));
  }

  return server;
}

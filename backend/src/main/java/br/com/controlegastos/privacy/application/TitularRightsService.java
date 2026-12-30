package br.com.controlegastos.privacy.application;

import br.com.controlegastos.identity.application.AccountClosureService;
import br.com.controlegastos.identity.application.AuthenticationService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TitularRightsService {

    private final AuthenticationService authentication;
    private final AccountClosureService accountClosure;
    private final JdbcTemplate jdbc;

    public TitularRightsService(
            AuthenticationService authentication,
            AccountClosureService accountClosure,
            JdbcTemplate jdbc) {
        this.authentication = authentication;
        this.accountClosure = accountClosure;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> exportCurrentTitular() {
        UUID userId = authentication.currentUserId();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("identity", accountClosure.exportIdentity(userId));
        payload.put("income", exportIncome(userId));
        payload.put("envelopes", exportEnvelopes(userId));
        payload.put("ledgerEntries", exportLedger(userId));
        payload.put("ledgerEntryRevisions", exportLedgerRevisions(userId));
        payload.put("recurringEntries", exportRecurringEntries(userId));
        payload.put("recurringOccurrences", exportRecurringOccurrences(userId));
        payload.put("subscriptionSuggestionDismissals", exportSubscriptionDismissals(userId));
        payload.put("notificationPreferences", exportNotificationPreferences(userId));
        payload.put("webPushSubscriptions", exportWebPushSubscriptions(userId));
        payload.put("stockLots", exportStockLots(userId));
        payload.put("cdbPositions", exportCdbPositions(userId));
        payload.put("treasuryPositions", exportTreasuryPositions(userId));
        payload.put("savingsDeposits", exportSavingsDeposits(userId));
        payload.put("investmentIncomes", exportInvestmentIncomes(userId));
        payload.put("portfolioSnapshots", exportPortfolioSnapshots(userId));
        payload.put("stockSales", exportStockSales(userId));
        payload.put("priceCeilingSettings", exportPriceCeilingSettings(userId));
        payload.put("priceCeilingAssets", exportPriceCeilingAssets(userId));
        payload.put("businessProfile", exportBusinessProfile(userId));
        payload.put("businessRevenues", exportBusinessRevenues(userId));
        payload.put("dasPayments", exportDasPayments(userId));
        payload.put("extraIncomes", exportExtraIncomes(userId));
        payload.put("settlements", exportSettlements(userId));
        payload.put("monthClosingAcks", exportMonthClosingAcks(userId));
        payload.put("pendingExpenses", exportPendingExpenses(userId));
        Map<String, Object> note = exportUserNote(userId);
        if (note != null) {
            payload.put("userNote", note);
        }
        payload.put("optionalModulePreferences", exportOptionalModulePreferences(userId));
        Map<String, Object> budgetSplit = exportBudgetSplit(userId);
        if (budgetSplit != null) {
            payload.put("budgetSplit", budgetSplit);
        }
        return payload;
    }

    @Transactional
    public void eraseCurrentTitular(String password) {
        eraseCurrentTitular(password, null);
    }

    @Transactional
    public void eraseCurrentTitular(String password, String reauthToken) {
        UUID userId = authentication.currentUserId();
        boolean passwordPresent = password != null && !password.isBlank();
        boolean reauthPresent = reauthToken != null && !reauthToken.isBlank();
        if (passwordPresent == reauthPresent) {
            throw new IllegalArgumentException("Informe a senha ou a prova de reautenticação");
        }
        eraseFinancialData(userId);
        if (passwordPresent) {
            accountClosure.closeAccount(userId, password);
        } else {
            accountClosure.closeAccountWithReauth(userId, authentication.currentSessionId(), reauthToken);
        }
    }

    private void eraseFinancialData(UUID userId) {
        jdbc.update("DELETE FROM cdb_position WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM stock_lot WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM treasury_position WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM savings_deposit WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM investment_income WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM portfolio_snapshot WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM stock_sale WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM price_ceiling_setting WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM price_ceiling_asset WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM business_profile WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM business_revenue WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM das_payment WHERE owner_id = ?", userId);
        // A linha de user_account fica (ADR-0023), então o ON DELETE CASCADE destas nunca dispara.
        jdbc.update("DELETE FROM income_entry WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM month_closing_ack WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM in_app_alert WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM envelope WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM budget_split_part WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM budget_split WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM notification_preference WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM web_push_subscription WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM user_note WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM optional_module_preference WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM pending_expense WHERE requester_id = ?", userId);
        jdbc.update("DELETE FROM envelope_participant WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM income_revision WHERE owner_id = ?", userId);
        jdbc.update("DELETE FROM monthly_income WHERE owner_id = ?", userId);
    }

    private List<Map<String, Object>> exportStockSales(UUID userId) {
        return rows("""
                SELECT id, ticker, quantity, unit_price::text AS "unitPrice", 'BRL' AS currency,
                       sale_date AS "saleDate", created_at AS "createdAt"
                FROM stock_sale
                WHERE owner_id = ?
                ORDER BY sale_date, created_at
                """, userId);
    }

    private List<Map<String, Object>> exportPriceCeilingSettings(UUID userId) {
        return rows("""
                SELECT default_method AS "defaultMethod", bazin_yield::text AS "bazinYield"
                FROM price_ceiling_setting
                WHERE owner_id = ?
                """, userId);
    }

    private List<Map<String, Object>> exportPriceCeilingAssets(UUID userId) {
        return rows("""
                SELECT ticker, method, manual_price::text AS "manualPrice",
                       annual_dividend_per_share::text AS "annualDividendPerShare", 'BRL' AS currency,
                       bazin_yield::text AS "bazinYield", lpa::text AS "lpa", vpa::text AS "vpa"
                FROM price_ceiling_asset
                WHERE owner_id = ?
                ORDER BY ticker
                """, userId);
    }

    private List<Map<String, Object>> exportBusinessProfile(UUID userId) {
        return rows("""
                SELECT type, opening_date AS "openingDate", budget_mode AS "budgetMode", active,
                       created_at AS "createdAt", updated_at AS "updatedAt"
                FROM business_profile
                WHERE owner_id = ?
                """, userId);
    }

    private List<Map<String, Object>> exportBusinessRevenues(UUID userId) {
        return rows("""
                SELECT id, amount::text AS amount, 'BRL' AS currency, description, received_on AS "receivedOn",
                       created_at AS "createdAt", removed_at AS "removedAt"
                FROM business_revenue
                WHERE owner_id = ?
                ORDER BY received_on, created_at
                """, userId);
    }

    private List<Map<String, Object>> exportDasPayments(UUID userId) {
        return rows("""
                SELECT competence, paid_at AS "paidAt"
                FROM das_payment
                WHERE owner_id = ?
                ORDER BY competence
                """, userId);
    }

    private List<Map<String, Object>> exportTreasuryPositions(UUID userId) {
        return rows("""
                SELECT id, type, maturity_date AS "maturityDate", quantity::text AS quantity,
                       unit_price::text AS "unitPrice", 'BRL' AS currency, purchase_date AS "purchaseDate",
                       created_at AS "createdAt"
                FROM treasury_position
                WHERE owner_id = ?
                ORDER BY purchase_date, created_at
                """, userId);
    }

    private List<Map<String, Object>> exportSavingsDeposits(UUID userId) {
        return rows("""
                SELECT id, amount::text AS amount, 'BRL' AS currency, deposit_date AS "depositDate",
                       created_at AS "createdAt"
                FROM savings_deposit
                WHERE owner_id = ?
                ORDER BY deposit_date, created_at
                """, userId);
    }

    private List<Map<String, Object>> exportInvestmentIncomes(UUID userId) {
        return rows("""
                SELECT id, ticker, type, payment_date AS "paymentDate", gross_amount::text AS "grossAmount",
                       'BRL' AS currency, created_at AS "createdAt"
                FROM investment_income
                WHERE owner_id = ?
                ORDER BY payment_date, created_at
                """, userId);
    }

    private List<Map<String, Object>> exportPortfolioSnapshots(UUID userId) {
        return rows("""
                SELECT month, complete, 'BRL' AS currency,
                       fixed_income_cost::text AS "fixedIncomeCost", fixed_income_current::text AS "fixedIncomeCurrent",
                       treasury_cost::text AS "treasuryCost", treasury_current::text AS "treasuryCurrent",
                       savings_cost::text AS "savingsCost", savings_current::text AS "savingsCurrent",
                       stocks_cost::text AS "stocksCost", stocks_current::text AS "stocksCurrent",
                       fiis_cost::text AS "fiisCost", fiis_current::text AS "fiisCurrent",
                       fiagros_cost::text AS "fiagrosCost", fiagros_current::text AS "fiagrosCurrent",
                       recorded_at AS "recordedAt"
                FROM portfolio_snapshot
                WHERE owner_id = ?
                ORDER BY month
                """, userId);
    }

    private List<Map<String, Object>> exportExtraIncomes(UUID userId) {
        return rows("""
                SELECT id, amount::text AS amount, 'BRL' AS currency, description, occurred_on AS "occurredOn",
                       competence, created_at AS "createdAt", deleted_at AS "deletedAt"
                FROM income_entry
                WHERE owner_id = ?
                ORDER BY occurred_on, created_at
                """, userId);
    }

    /** A outra parte sai só como identificador. */
    private List<Map<String, Object>> exportSettlements(UUID userId) {
        return jdbc.query(
                """
                SELECT p.id, p.envelope_id, p.payer_id, p.receiver_id, p.amount::text AS amount, v.currency,
                       p.registered_at
                FROM settlement_payment p JOIN envelope v ON v.id = p.envelope_id
                WHERE p.payer_id = ? OR p.receiver_id = ?
                ORDER BY p.registered_at
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getObject("id", UUID.class).toString());
                    row.put("envelopeId", rs.getObject("envelope_id", UUID.class).toString());
                    row.put("payerId", rs.getObject("payer_id", UUID.class).toString());
                    row.put("receiverId", rs.getObject("receiver_id", UUID.class).toString());
                    row.put("amount", rs.getString("amount"));
                    row.put("currency", rs.getString("currency"));
                    row.put("registeredAt", rs.getTimestamp("registered_at").toInstant().toString());
                    return row;
                },
                userId,
                userId);
    }

    private List<Map<String, Object>> exportMonthClosingAcks(UUID userId) {
        return rows("""
                SELECT month, seen_at AS "seenAt"
                FROM month_closing_ack
                WHERE owner_id = ?
                ORDER BY month
                """, userId);
    }

    private List<Map<String, Object>> exportPendingExpenses(UUID userId) {
        return rows("""
                SELECT p.id, p.envelope_id AS "envelopeId", p.amount::text AS amount, v.currency, p.description,
                       p.occurred_at AS "occurredAt", p.status, p.decided_by AS "decidedBy",
                       p.decided_at AS "decidedAt", p.ledger_entry_id AS "ledgerEntryId", p.created_at AS "createdAt"
                FROM pending_expense p JOIN envelope v ON v.id = p.envelope_id
                WHERE p.requester_id = ?
                ORDER BY p.created_at
                """, userId);
    }

    /** As colunas saem com o apelido da consulta; datas, instantes e ids viram texto ISO. */
    private List<Map<String, Object>> rows(String sql, UUID userId) {
        return jdbc.query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            var columns = rs.getMetaData();
            for (int i = 1; i <= columns.getColumnCount(); i++) {
                Object value = rs.getObject(i);
                row.put(columns.getColumnLabel(i), switch (value) {
                    case java.sql.Timestamp timestamp -> timestamp.toInstant().toString();
                    case java.sql.Date date -> date.toLocalDate().toString();
                    case UUID id -> id.toString();
                    case null, default -> value;
                });
            }
            return row;
        }, userId);
    }

    /** Lotes de ativos da B3 (ADR-0034); o custo de aquisição é derivado e fica fora. */
    private List<Map<String, Object>> exportStockLots(UUID userId) {
        return jdbc.query(
                """
                SELECT id, ticker, asset_type, quantity, unit_price::text AS unit_price, purchase_date, created_at
                FROM stock_lot
                WHERE owner_id = ?
                ORDER BY purchase_date, ticker, created_at
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getObject("id", UUID.class).toString());
                    row.put("ticker", rs.getString("ticker"));
                    row.put("assetType", rs.getString("asset_type"));
                    row.put("quantity", rs.getLong("quantity"));
                    row.put("unitPrice", rs.getString("unit_price"));
                    row.put("currency", "BRL");
                    row.put("purchaseDate", rs.getDate("purchase_date").toLocalDate().toString());
                    row.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
                    return row;
                },
                userId);
    }

    /** Posições de CDB (ADR-0034, ADR-0039); o estimado é derivado e fica fora. */
    private List<Map<String, Object>> exportCdbPositions(UUID userId) {
        return jdbc.query(
                """
                SELECT id, product, principal::text AS principal, indexer, annual_rate::text AS annual_rate,
                       cdi_percent::text AS cdi_percent,
                       start_date, maturity_date, created_at
                FROM cdb_position
                WHERE owner_id = ?
                ORDER BY start_date, created_at
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getObject("id", UUID.class).toString());
                    row.put("product", rs.getString("product"));
                    row.put("principal", rs.getString("principal"));
                    row.put("currency", "BRL");
                    row.put("indexer", rs.getString("indexer"));
                    row.put("annualRate", rs.getString("annual_rate"));
                    row.put("cdiPercent", rs.getString("cdi_percent"));
                    row.put("startDate", rs.getDate("start_date").toLocalDate().toString());
                    row.put("maturityDate", rs.getDate("maturity_date").toLocalDate().toString());
                    row.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
                    return row;
                },
                userId);
    }

    private List<Map<String, Object>> exportIncome(UUID userId) {
        return jdbc.query(
                """
                SELECT effective_month, amount::text AS amount, updated_at, version
                FROM monthly_income
                WHERE owner_id = ?
                ORDER BY effective_month
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("effectiveMonth", rs.getDate("effective_month").toLocalDate().toString());
                    row.put("amount", rs.getString("amount"));
                    row.put("currency", "BRL");
                    row.put("updatedAt", rs.getTimestamp("updated_at").toInstant().toString());
                    row.put("version", rs.getLong("version"));
                    return row;
                },
                userId);
    }

    private List<Map<String, Object>> exportEnvelopes(UUID userId) {
        return jdbc.query(
                """
                SELECT id, name, purpose, base_amount::text AS base_amount,
                       to_char(target_month, 'YYYY-MM') AS target_month, context, currency,
                       planned_amount::text AS planned_amount, start_date::text AS start_date,
                       end_date::text AS end_date, created_at, archived_at
                FROM envelope
                WHERE owner_id = ?
                ORDER BY created_at
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getObject("id", UUID.class).toString());
                    row.put("name", rs.getString("name"));
                    row.put("purpose", rs.getString("purpose"));
                    row.put("baseAmount", rs.getString("base_amount"));
                    row.put("targetMonth", rs.getString("target_month"));
                    row.put("context", rs.getString("context"));
                    row.put("currency", rs.getString("currency"));
                    row.put("plannedAmount", rs.getString("planned_amount"));
                    row.put("startDate", rs.getString("start_date"));
                    row.put("endDate", rs.getString("end_date"));
                    row.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
                    row.put("archivedAt", rs.getTimestamp("archived_at") == null
                            ? null
                            : rs.getTimestamp("archived_at").toInstant().toString());
                    return row;
                },
                userId);
    }

    private List<Map<String, Object>> exportLedger(UUID userId) {
        return jdbc.query(
                """
                SELECT l.id, l.envelope_id, l.kind, l.amount::text AS amount, v.currency, l.occurred_at, l.description,
                       l.author_id, l.created_at, l.deleted_at, l.import_fingerprint
                FROM ledger_entry l JOIN envelope v ON v.id = l.envelope_id
                WHERE l.owner_id = ? OR l.author_id = ?
                ORDER BY l.occurred_at, l.created_at
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getObject("id", UUID.class).toString());
                    row.put("envelopeId", rs.getObject("envelope_id", UUID.class).toString());
                    row.put("kind", rs.getString("kind"));
                    row.put("amount", rs.getString("amount"));
                    row.put("currency", rs.getString("currency"));
                    row.put("occurredAt", rs.getDate("occurred_at").toLocalDate().toString());
                    row.put("description", rs.getString("description"));
                    row.put("authorId", rs.getObject("author_id", UUID.class).toString());
                    row.put("importFingerprint", rs.getString("import_fingerprint"));
                    row.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
                    row.put("deletedAt", rs.getTimestamp("deleted_at") == null
                            ? null
                            : rs.getTimestamp("deleted_at").toInstant().toString());
                    return row;
                },
                userId,
                userId);
    }

    /** Sugestões de assinatura ignoradas (ADR-0043); a exclusão vem em cascata com a verba. */
    private List<Map<String, Object>> exportSubscriptionDismissals(UUID userId) {
        return jdbc.query(
                """
                SELECT d.envelope_id, d.description_key, d.created_at
                FROM subscription_suggestion_dismissal d
                JOIN envelope e ON e.id = d.envelope_id
                WHERE e.owner_id = ?
                ORDER BY d.created_at
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("envelopeId", rs.getObject("envelope_id", UUID.class).toString());
                    row.put("descriptionKey", rs.getString("description_key"));
                    row.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
                    return row;
                },
                userId);
    }

    private Map<String, Object> exportNotificationPreferences(UUID userId) {
        List<Map<String, Object>> rows = jdbc.query(
                """
                SELECT daily_reminder, negative_balance, shared_expense, price_increase, bill_due, mei_limit, das_due,
                       to_char(reminder_time, 'HH24:MI') AS reminder_time, last_reminder_date, updated_at
                FROM notification_preference
                WHERE user_id = ?
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("dailyReminder", rs.getBoolean("daily_reminder"));
                    row.put("negativeBalance", rs.getBoolean("negative_balance"));
                    row.put("sharedExpense", rs.getBoolean("shared_expense"));
                    row.put("priceIncrease", rs.getBoolean("price_increase"));
                    row.put("billDue", rs.getBoolean("bill_due"));
                    row.put("meiLimit", rs.getBoolean("mei_limit"));
                    row.put("dasDue", rs.getBoolean("das_due"));
                    row.put("reminderTime", rs.getString("reminder_time"));
                    row.put("lastReminderDate", rs.getDate("last_reminder_date") == null
                            ? null
                            : rs.getDate("last_reminder_date").toLocalDate().toString());
                    row.put("updatedAt", rs.getTimestamp("updated_at").toInstant().toString());
                    return row;
                },
                userId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** Só existe quando a pessoa gravou uma anotação. */
    private Map<String, Object> exportUserNote(UUID userId) {
        List<Map<String, Object>> rows = jdbc.query(
                "SELECT text, updated_at FROM user_note WHERE user_id = ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("text", rs.getString("text"));
                    row.put("updatedAt", rs.getTimestamp("updated_at").toInstant().toString());
                    return row;
                },
                userId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** Divisão de renda salva (ADR-0057); só existe depois de uma confirmação. */
    private Map<String, Object> exportBudgetSplit(UUID userId) {
        List<Map<String, Object>> rows = rows("""
                SELECT s.template, s.updated_at AS "updatedAt", p.name, p.purpose,
                       p.wealth_allocation AS "wealthAllocation", p.percentage
                FROM budget_split s JOIN budget_split_part p ON p.owner_id = s.owner_id
                WHERE s.owner_id = ?
                ORDER BY p.position
                """, userId);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> split = new LinkedHashMap<>();
        split.put("template", rows.getFirst().get("template"));
        split.put("updatedAt", rows.getFirst().get("updatedAt"));
        split.put("parts", rows.stream().map(row -> {
            Map<String, Object> part = new LinkedHashMap<>(row);
            part.keySet().removeAll(List.of("template", "updatedAt"));
            return part;
        }).toList());
        return split;
    }

    /** Sem linha, os três módulos opcionais estão desligados. */
    private Map<String, Object> exportOptionalModulePreferences(UUID userId) {
        List<Map<String, Object>> rows = jdbc.query(
                "SELECT carteira, business, agents FROM optional_module_preference WHERE user_id = ?",
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("carteira", rs.getBoolean("carteira"));
                    row.put("business", rs.getBoolean("business"));
                    row.put("agents", rs.getBoolean("agents"));
                    return row;
                },
                userId);
        if (rows.isEmpty()) {
            Map<String, Object> defaults = new LinkedHashMap<>();
            defaults.put("carteira", false);
            defaults.put("business", false);
            defaults.put("agents", false);
            return defaults;
        }
        return rows.getFirst();
    }

    /** Endpoint e datas; as chaves p256dh/auth ficam fora (ADR-0033). */
    private List<Map<String, Object>> exportWebPushSubscriptions(UUID userId) {
        return jdbc.query(
                """
                SELECT endpoint, created_at, last_success_at
                FROM web_push_subscription
                WHERE user_id = ?
                ORDER BY created_at
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("endpoint", rs.getString("endpoint"));
                    row.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
                    row.put("lastSuccessAt", rs.getTimestamp("last_success_at") == null
                            ? null
                            : rs.getTimestamp("last_success_at").toInstant().toString());
                    return row;
                },
                userId);
    }

    private List<Map<String, Object>> exportRecurringEntries(UUID userId) {
        return jdbc.query(
                """
                SELECT r.id, r.envelope_id, r.kind, r.amount::text AS amount, r.day_of_month, r.description,
                       r.active, r.first_competence, r.created_at, r.deleted_at
                FROM recurring_entry r
                JOIN envelope e ON e.id = r.envelope_id
                WHERE e.owner_id = ?
                ORDER BY r.created_at
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getObject("id", UUID.class).toString());
                    row.put("envelopeId", rs.getObject("envelope_id", UUID.class).toString());
                    row.put("kind", rs.getString("kind"));
                    row.put("amount", rs.getString("amount"));
                    row.put("currency", "BRL");
                    row.put("dayOfMonth", rs.getInt("day_of_month"));
                    row.put("description", rs.getString("description"));
                    row.put("active", rs.getBoolean("active"));
                    row.put("firstCompetence", rs.getDate("first_competence").toLocalDate().toString().substring(0, 7));
                    row.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
                    row.put("deletedAt", rs.getTimestamp("deleted_at") == null
                            ? null
                            : rs.getTimestamp("deleted_at").toInstant().toString());
                    return row;
                },
                userId);
    }

    private List<Map<String, Object>> exportRecurringOccurrences(UUID userId) {
        return jdbc.query(
                """
                SELECT o.id, o.recurring_entry_id, o.competence, o.due_date, o.suggested_amount::text AS suggested_amount,
                       o.status, o.ledger_entry_id, o.resolved_at, o.created_at
                FROM recurring_occurrence o
                JOIN envelope e ON e.id = o.envelope_id
                WHERE e.owner_id = ?
                ORDER BY o.due_date, o.created_at
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getObject("id", UUID.class).toString());
                    row.put("recurringEntryId", rs.getObject("recurring_entry_id", UUID.class).toString());
                    row.put("competence", rs.getDate("competence").toLocalDate().toString().substring(0, 7));
                    row.put("dueDate", rs.getDate("due_date").toLocalDate().toString());
                    row.put("suggestedAmount", rs.getString("suggested_amount"));
                    row.put("currency", "BRL");
                    row.put("status", rs.getString("status"));
                    UUID ledgerEntryId = rs.getObject("ledger_entry_id", UUID.class);
                    row.put("ledgerEntryId", ledgerEntryId == null ? null : ledgerEntryId.toString());
                    row.put("resolvedAt", rs.getTimestamp("resolved_at") == null
                            ? null
                            : rs.getTimestamp("resolved_at").toInstant().toString());
                    row.put("createdAt", rs.getTimestamp("created_at").toInstant().toString());
                    return row;
                },
                userId);
    }

    private List<Map<String, Object>> exportLedgerRevisions(UUID userId) {
        return jdbc.query(
                """
                SELECT r.id, r.ledger_entry_id, r.action, r.actor_user_id, r.previous_envelope_id,
                       r.previous_amount::text AS previous_amount, v.currency, r.previous_description, r.changed_at
                FROM ledger_entry_revision r
                JOIN ledger_entry l ON l.id = r.ledger_entry_id JOIN envelope v ON v.id = l.envelope_id
                WHERE r.owner_id = ? OR r.actor_user_id = ?
                ORDER BY r.changed_at, r.id
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getObject("id", UUID.class).toString());
                    row.put("ledgerEntryId", rs.getObject("ledger_entry_id", UUID.class).toString());
                    row.put("action", rs.getString("action"));
                    row.put("actorUserId", rs.getObject("actor_user_id", UUID.class).toString());
                    row.put("previousEnvelopeId", rs.getObject("previous_envelope_id", UUID.class).toString());
                    row.put("previousAmount", rs.getString("previous_amount"));
                    row.put("currency", rs.getString("currency"));
                    row.put("previousDescription", rs.getString("previous_description"));
                    row.put("changedAt", rs.getTimestamp("changed_at").toInstant().toString());
                    return row;
                },
                userId,
                userId);
    }
}

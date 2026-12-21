-- Reinício de meta de aporte (GOAL): 1º dia do mês a partir do qual planejado, aportado e saldo voltam a ser contados.
ALTER TABLE envelope ADD COLUMN goal_reset_month DATE;

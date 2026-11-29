package fr.helix.spawnerrush.economy.model;

import java.math.BigDecimal;

/**
 * Résultat d'une opération.
 *
 * @param balance      nouveau solde du compte principal (débité pour un transfert)
 * @param otherBalance nouveau solde du compte crédité lors d'un transfert, sinon null
 */
public record Result(Status status, BigDecimal balance, BigDecimal otherBalance) {

    public enum Status {
        SUCCESS,
        INVALID_AMOUNT,
        NO_ACCOUNT,
        INSUFFICIENT_FUNDS,
        BALANCE_LIMIT,
        SAME_ACCOUNT,
        ERROR
    }

    public static Result of(Status status) {
        return new Result(status, null, null);
    }

    public boolean success() {
        return status == Status.SUCCESS;
    }
}

package com.villagemod.core.need;

// Como está UMA necessidade agora: quanto tem no estoque e quanto a vila gasta por dia.
// Os dias e o estado são CALCULADOS a partir disso (por isso não precisam ser salvos).
//
// Ex.: 12 pães, 4 moradores comendo 1 por dia -> supply 12, perDay 4 -> 3 dias -> OK.
public record NeedReport(NeedType type, int supply, int perDay) {

    // Dá para quantos dias inteiros. Sem ninguém consumindo, nunca acaba (Integer.MAX_VALUE).
    public int days() {
        return perDay <= 0 ? Integer.MAX_VALUE : supply / perDay;
    }

    public NeedStatus status() {
        if (perDay <= 0) {
            return NeedStatus.OK; // ninguém precisa (vila sem moradores)
        }
        if (supply <= 0) {
            return NeedStatus.MISSING;
        }
        return days() >= NeedStatus.OK_DAYS ? NeedStatus.OK : NeedStatus.LOW;
    }
}

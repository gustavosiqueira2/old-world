package com.villagemod.core.need;

// O ESTADO de uma necessidade, calculado pelo estoque (nunca salvo):
//   OK       -> dá para 3 dias ou mais
//   LOW      -> tem alguma coisa, mas menos de 3 dias ("baixa")
//   MISSING  -> não tem nada ("faltando")
public enum NeedStatus {
    OK("ok"),
    LOW("low"),
    MISSING("missing");

    // Com estoque para esta quantidade de dias (ou mais), a necessidade está ok.
    public static final int OK_DAYS = 3;

    private final String id;

    NeedStatus(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    // Chave de tradução ("ok", "baixa", "faltando").
    public String nameKey() {
        return "need_status.villagemod." + id;
    }

    public static NeedStatus fromId(String id) {
        for (NeedStatus status : values()) {
            if (status.id.equals(id)) {
                return status;
            }
        }
        return OK;
    }
}

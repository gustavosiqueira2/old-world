package com.villagemod.core.need;

import org.jspecify.annotations.Nullable;

// As NECESSIDADES da vila (H5.1). Java puro.
//
// Por enquanto só existe COMIDA. Para criar uma nova (água, fé, lazer...):
//  1) um valor novo aqui;
//  2) no mundo (world/VillageNeeds), dizer quais itens atendem a ela e quanto cada morador gasta por dia;
//  3) a tradução "need.villagemod.<id>".
// O painel e o /village info mostram todas as necessidades desta lista sozinhos.
public enum NeedType {
    FOOD("food");

    private final String id;

    NeedType(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    // A necessidade com este id (ou null se não existe, ex.: um id de uma versão mais nova do mod).
    @Nullable
    public static NeedType fromId(String id) {
        for (NeedType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }

    // Chave de tradução do nome ("Comida").
    public String nameKey() {
        return "need.villagemod." + id;
    }
}

package com.villagemod.core.village;

// A rotina diária da vila, em horários do Minecraft. Java puro.
//
// Um dia do Minecraft tem 24000 ticks (20 minutos reais):
//      0 = nascer do sol    6000 = meio-dia    12000 = pôr do sol    18000 = meia-noite
public final class DailySchedule {
    private DailySchedule() {
    }

    public static final long TICKS_PER_DAY = 24000;

    // A partir desta hora ("quase de noite", um pouco antes do pôr do sol)
    // os moradores se reúnem no centro da vila, e ficam lá até amanhecer.
    public static final long GATHER_START = 11000;

    // "timeOfDay" pode ser o tempo total do mundo (que passa de 24000 depois do primeiro dia);
    // o % (resto da divisão) transforma em "hora do dia de hoje", de 0 a 23999.
    public static boolean isGatheringTime(long timeOfDay) {
        long hour = Math.floorMod(timeOfDay, TICKS_PER_DAY);
        return hour >= GATHER_START;
    }
}

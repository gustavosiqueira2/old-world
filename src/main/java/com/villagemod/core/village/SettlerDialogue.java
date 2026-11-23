package com.villagemod.core.village;

import java.util.random.RandomGenerator;

// Escolhe o que o morador fala. Java puro.
// Esta classe NÃO guarda o texto das frases, só a CHAVE de tradução
// (ex.: "dialogue.villagemod.work.3"). O texto fica no pt_br.json e no en_us.json,
// assim cada jogador lê no próprio idioma.
public final class SettlerDialogue {
    private SettlerDialogue() {
    }

    // Os assuntos de conversa e quantas frases cada um tem.
    // Ao escrever frases novas no ModLanguageProvider, aumente o número aqui.
    public enum Topic {
        WORK("work", 5),
        LIFE("life", 5),
        WEATHER_CLEAR("weather.clear", 3),
        WEATHER_RAIN("weather.rain", 4);

        private final String key;
        private final int lineCount;

        Topic(String key, int lineCount) {
            this.key = key;
            this.lineCount = lineCount;
        }

        public int lineCount() {
            return lineCount;
        }

        // Chave da frase número "line" (começando em 1): "dialogue.villagemod.<assunto>.<número>".
        public String lineKey(int line) {
            return "dialogue.villagemod." + key + "." + line;
        }
    }

    // Sorteia uma frase. Se estiver chovendo, metade das vezes ele comenta a chuva.
    public static String randomLineKey(boolean raining, RandomGenerator random) {
        Topic topic;
        if (raining && random.nextBoolean()) {
            topic = Topic.WEATHER_RAIN;
        } else {
            Topic[] normalTopics = {Topic.WORK, Topic.LIFE, Topic.WEATHER_CLEAR};
            topic = normalTopics[random.nextInt(normalTopics.length)];
            // Com chuva não faz sentido elogiar o tempo bom: troca por trabalho.
            if (raining && topic == Topic.WEATHER_CLEAR) {
                topic = Topic.WORK;
            }
        }
        return topic.lineKey(1 + random.nextInt(topic.lineCount()));
    }
}

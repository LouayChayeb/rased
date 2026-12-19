package com.rased.assistant;

import com.rased.assistant.port.Embedder;
import java.util.Locale;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * No model in integration tests: a bag-of-words vector (one slot per word hash), so texts sharing
 * words are close. Import it to replace the Ollama embedder.
 */
@TestConfiguration(proxyBeanMethods = false)
public class BagOfWordsEmbedder {

    public static final Embedder EMBEDDER = new Embedder() {
        @Override
        public float[] embed(String text) {
            float[] v = new float[768];
            for (String word : text.toLowerCase(Locale.ROOT).split("\\W+")) {
                v[Math.floorMod(word.hashCode(), 768)] += 1;
            }
            v[0] += 0.001f; // never all zeros (cosine distance needs a length)
            return v;
        }

        @Override
        public String modelVersion() {
            return "test:bag-of-words";
        }

        @Override
        public int dimensions() {
            return 768;
        }
    };

    @Bean
    @Primary
    Embedder bagOfWordsEmbedder() {
        return EMBEDDER;
    }
}

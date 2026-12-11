package com.example.smartSearch.service;

import java.util.Locale;

import com.example.smartSearch.ImageStorageService;
import com.example.smartSearch.dto.AiLocationPrediction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;

@Service
public class SmartSearchService {

    private static final Logger logger = LoggerFactory.getLogger(SmartSearchService.class);

    private final ChatClient chatClient;
    private final ImageStorageService imageStorageService;
    private final String geminiApiKey;

    public SmartSearchService(
            ChatClient.Builder chatClientBuilder,
            ImageStorageService imageStorageService,
            @Value("${spring.ai.google.genai.api-key:}") String geminiApiKey) {
        this.chatClient = chatClientBuilder.build();
        this.imageStorageService = imageStorageService;
        this.geminiApiKey = geminiApiKey;
    }

    public AiLocationPrediction predictLocationFromS3Image(String filename) {
        if (geminiApiKey == null || geminiApiKey.isBlank()) {
            logger.warn("GEMINI_API_KEY saknas – hoppar över AI-platsanalys.");
            return new AiLocationPrediction(false, null, null, null, "GEMINI_API_KEY saknas i .env");
        }

        try {
            byte[] imageBytes = imageStorageService.loadImageBytes(filename);
            MimeType mimeType = resolveMimeType(filename);

            String prompt = """
                    Du är en expert på geografisk bildanalys. Analysera bilden och avgör var i världen den är tagen.
                    Titta efter landmärken, byggnader, skyltar, natur, arkitektur, vägmarkeringar och omgivning.
                    Om du kan identifiera platsen eller staden med rimlig säkerhet:
                    - Sätt found till true.
                    - Ange locationName på svenska (t.ex. "Eiffeltornet, Paris, Frankrike" eller "Västerås slott, Västerås, Sverige").
                    - Ange ungefärlig latitude och longitude som decimaltal.
                    - Ge en kort motivering på svenska i reasoning (max 1-2 meningar).
                    Om bilden är helt omöjlig att koppla till en geografisk plats (t.ex. en närbild på en kaffekopp inomhus utan ledtrådar):
                    - Sätt found till false och lämna koordinaterna som null.
                    """;

            AiLocationPrediction prediction = chatClient.prompt()
                    .user(userSpec -> userSpec
                            .text(prompt)
                            .media(mimeType, new ByteArrayResource(imageBytes)))
                    .call()
                    .entity(AiLocationPrediction.class);

            if (prediction == null || !prediction.found()
                    || prediction.latitude() == null || prediction.longitude() == null) {
                return new AiLocationPrediction(false, null, null, null,
                        prediction != null ? prediction.reasoning() : "AI kunde inte avgöra platsen.");
            }

            return prediction;
        } catch (Exception exception) {
            logger.error("Fel vid anrop till Google Gemini API för filen {}", filename, exception);
            return new AiLocationPrediction(false, null, null, null,
                    "Kunde inte kontakta AI-tjänsten just nu.");
        }
    }

    private MimeType resolveMimeType(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return MimeTypeUtils.IMAGE_PNG;
        }
        if (lower.endsWith(".gif")) {
            return MimeTypeUtils.IMAGE_GIF;
        }
        return MimeTypeUtils.IMAGE_JPEG;
    }
}


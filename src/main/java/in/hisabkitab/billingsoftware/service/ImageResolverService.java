package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Service
@Slf4j
public class ImageResolverService {

    private final GeminiService geminiService;

    public ImageResolverService(GeminiService geminiService) {
        this.geminiService = geminiService;
    }

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    public String resolveItemImageUrl(String itemName, String categoryName) {
        String prompt = """
                Generate a photorealistic square retail catalog image representing this product: %s.
                Product category: %s.
                Center one product on a clean neutral studio background with clear lighting and realistic detail.
                Do not add words, logos, labels, prices, or barcodes. Do not invent a recognizable brand or claim this is an exact package photo.
                Return the generated image only.
                """.formatted(safeText(itemName), safeText(categoryName));
        return resolveImageUrl(itemName, categoryName, prompt, "ai-item-");
    }

    public String resolveCategoryImageUrl(String categoryName) {
        String prompt = """
                Create a clean square category illustration for a retail store catalog.
                Category: %s.
                Show a simple recognizable group of products related to the category on a neat light background.
                Use no words, logos, labels, prices, or barcodes. This is an illustrative image, not a verified product photo.
                """.formatted(safeText(categoryName));
        return resolveImageUrl(categoryName, "", prompt, "ai-cat-");
    }

    private String resolveImageUrl(String primaryName, String secondaryContext, String prompt, String filePrefix) {
        try {
            GeminiService.GeneratedImage generated = geminiService.generateImage(prompt);
            byte[] imageBytes;
            try {
                imageBytes = Base64.getDecoder().decode(generated.base64());
            } catch (IllegalArgumentException ex) {
                throw new BusinessException("Gemini returned an invalid catalog image.");
            }
            if (imageBytes.length == 0) {
                throw new BusinessException("Gemini returned an empty catalog image.");
            }

            String mimeType = generated.mimeType() == null ? "image/png" : generated.mimeType().toLowerCase(Locale.ROOT);
            String extension = switch (mimeType) {
                case "image/jpeg", "image/jpg" -> ".jpg";
                case "image/webp" -> ".webp";
                case "image/png" -> ".png";
                default -> throw new BusinessException("Gemini returned an unsupported catalog image format.");
            };
            String fileName = filePrefix + UUID.randomUUID() + extension;
            Path uploadPath = Paths.get("uploads").toAbsolutePath().normalize();
            Files.createDirectories(uploadPath);
            Files.write(uploadPath.resolve(fileName), imageBytes);
            return appBaseUrl + "/uploads/" + fileName;
        } catch (RuntimeException | IOException ex) {
            log.warn("Gemini catalog image unavailable; using matched visual ({})", ex.getClass().getSimpleName());
            String fallbackUrl = ensureSvgInUploads(resolveVisualForItem(primaryName, secondaryContext));
            if (fallbackUrl.isBlank()) {
                log.warn("Catalog visual could not be written; saving without an image.");
                return "";
            }
            return fallbackUrl;
        }
    }

    private VisualSpec resolveVisualForItem(String itemName, String categoryName) {
        String text = ((itemName == null ? "" : itemName) + " " + (categoryName == null ? "" : categoryName))
                .toLowerCase(Locale.ROOT);
        if (containsAny(text, "fridge", "refrigerator", "cooler", "freezer", "ac", "washer", "appliance", "tv", "oven")) {
            return new VisualSpec("appliance", "#0f766e", "#134e4a", "APPLIANCE",
                    "<rect x='20' y='11' width='24' height='36' rx='3' fill='none' stroke='#fff' stroke-width='2.6'/><line x1='20' y1='25' x2='44' y2='25' stroke='#fbbf24' stroke-width='2.2'/><line x1='24' y1='16' x2='24' y2='21' stroke='#fff' stroke-width='2.2' stroke-linecap='round'/><line x1='24' y1='29' x2='24' y2='36' stroke='#fff' stroke-width='2.2' stroke-linecap='round'/>");
        }
        if (containsAny(text, "biscuit", "cookie", "snack", "chips", "namkeen", "cracker", "wafer", "chocolate", "candy")) {
            return new VisualSpec("snack", "#b45309", "#78350f", "SNACKS",
                    "<circle cx='32' cy='28' r='14' fill='#fde68a' opacity='0.22' stroke='#fff' stroke-width='2.6'/><circle cx='27' cy='24' r='2' fill='#fbbf24'/><circle cx='36' cy='25' r='2' fill='#fbbf24'/><circle cx='31' cy='32' r='2' fill='#fbbf24'/><circle cx='37' cy='33' r='1.7' fill='#fff'/>");
        }
        if (containsAny(text, "milk", "dairy", "curd", "paneer", "butter", "cheese", "ghee", "yogurt")) {
            return new VisualSpec("dairy", "#0284c7", "#0c4a6e", "DAIRY",
                    "<path d='M25 14h14l2 7v24H23V21l2-7z' fill='none' stroke='#fff' stroke-width='2.6' stroke-linejoin='round'/><line x1='23' y1='21' x2='41' y2='21' stroke='#bae6fd' stroke-width='2.2'/><path d='M27 31h10' stroke='#fbbf24' stroke-width='2.6' stroke-linecap='round'/>");
        }
        if (containsAny(text, "tea", "coffee", "juice", "soda", "cola", "water", "drink", "beverage", "shake")) {
            return new VisualSpec("beverage", "#7c3aed", "#4c1d95", "DRINK",
                    "<path d='M22 18h18l-2 25H24L22 18z' fill='none' stroke='#fff' stroke-width='2.6' stroke-linejoin='round'/><path d='M32 18l5-7' stroke='#fbbf24' stroke-width='2.4' stroke-linecap='round'/><line x1='23' y1='26' x2='39' y2='26' stroke='#ddd6fe' stroke-width='2'/>");
        }
        if (containsAny(text, "bread", "cake", "bakery", "pastry", "bun", "muffin", "donut", "croissant")) {
            return new VisualSpec("bakery", "#be185d", "#831843", "BAKERY",
                    "<path d='M18 33c0-8 6-14 14-14s14 6 14 14v8H18v-8z' fill='none' stroke='#fff' stroke-width='2.6' stroke-linejoin='round'/><path d='M22 33c3 2 6-2 10 0s7-2 10 0' fill='none' stroke='#fbbf24' stroke-width='2.2'/>");
        }
        if (containsAny(text, "phone", "mobile", "laptop", "cable", "charger", "earphone", "watch", "electronic", "usb")) {
            return new VisualSpec("electronics", "#2563eb", "#1e3a8a", "TECH",
                    "<rect x='22' y='12' width='20' height='32' rx='3' fill='none' stroke='#fff' stroke-width='2.6'/><circle cx='32' cy='39' r='1.8' fill='#fbbf24'/><line x1='28' y1='16' x2='36' y2='16' stroke='#93c5fd' stroke-width='2' stroke-linecap='round'/>");
        }
        if (containsAny(text, "rice", "atta", "flour", "dal", "oil", "sugar", "salt", "spice", "masala", "grocery", "fruit", "veg")) {
            return new VisualSpec("grocery", "#15803d", "#14532d", "GROCERY",
                    "<path d='M20 22h24l-2 22H22l-2-22z' fill='none' stroke='#fff' stroke-width='2.6' stroke-linejoin='round'/><path d='M26 22v-3a6 6 0 0 1 12 0v3' fill='none' stroke='#fbbf24' stroke-width='2.4'/>");
        }
        if (containsAny(text, "medicine", "tablet", "capsule", "syrup", "vitamin", "pharma", "health", "bandage")) {
            return new VisualSpec("pharmacy", "#dc2626", "#7f1d1d", "HEALTH",
                    "<rect x='18' y='16' width='28' height='24' rx='5' fill='none' stroke='#fff' stroke-width='2.6'/><path d='M32 22v12M26 28h12' stroke='#fbbf24' stroke-width='3' stroke-linecap='round'/>");
        }
        if (containsAny(text, "soap", "shampoo", "cream", "lotion", "perfume", "paste", "brush", "cosmetic", "care")) {
            return new VisualSpec("care", "#0891b2", "#164e63", "CARE",
                    "<rect x='24' y='20' width='16' height='24' rx='4' fill='none' stroke='#fff' stroke-width='2.6'/><path d='M29 20v-5h6v5M26 15h12' stroke='#fbbf24' stroke-width='2.4' stroke-linecap='round'/>");
        }
        if (containsAny(text, "shirt", "tshirt", "jeans", "dress", "shoe", "cloth", "apparel", "jacket", "cap")) {
            return new VisualSpec("apparel", "#4f46e5", "#312e81", "FASHION",
                    "<path d='M23 15l9 4 9-4 6 7-5 5-3-2v18H25V25l-3 2-5-5 6-7z' fill='none' stroke='#fff' stroke-width='2.4' stroke-linejoin='round'/>");
        }
        String initials = buildInitials(itemName);
        String safeKey = "item-" + initials.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "x");
        return new VisualSpec(safeKey, "#334155", "#0f172a", safeLabel(itemName),
                "<circle cx='32' cy='26' r='14' fill='#fbbf24' opacity='0.18' stroke='#fbbf24' stroke-width='2'/><text x='32' y='31' text-anchor='middle' fill='#ffffff' font-family='Arial,sans-serif' font-size='14' font-weight='bold'>" + initials + "</text>");
    }

    private boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) return true;
        }
        return false;
    }

    private String buildInitials(String itemName) {
        if (itemName == null || itemName.isBlank()) return "PR";
        String[] parts = itemName.trim().split("\\s+");
        if (parts.length == 1) {
            String clean = parts[0].replaceAll("[^A-Za-z0-9]", "");
            if (clean.isEmpty()) return "PR";
            return clean.substring(0, Math.min(2, clean.length())).toUpperCase(Locale.ROOT);
        }
        String a = parts[0].replaceAll("[^A-Za-z0-9]", "");
        String b = parts[1].replaceAll("[^A-Za-z0-9]", "");
        String res = (a.isEmpty() ? "" : a.substring(0, 1)) + (b.isEmpty() ? "" : b.substring(0, 1));
        return res.isEmpty() ? "PR" : res.toUpperCase(Locale.ROOT);
    }

    private String safeLabel(String itemName) {
        if (itemName == null || itemName.isBlank()) return "PRODUCT";
        String clean = itemName.trim().replaceAll("[^A-Za-z0-9 ]", "").trim();
        if (clean.isEmpty()) return "PRODUCT";
        return clean.substring(0, Math.min(10, clean.length())).toUpperCase(Locale.ROOT);
    }

    private String safeText(String value) {
        if (value == null || value.isBlank()) return "retail product";
        return value.trim().replaceAll("[\\r\\n]", " ").substring(0, Math.min(value.trim().length(), 120));
    }

    private String ensureSvgInUploads(VisualSpec spec) {
        String fileName = "auto-" + spec.key().toLowerCase() + ".svg";
        try {
            Path uploadPath = Paths.get("uploads").toAbsolutePath().normalize();
            Files.createDirectories(uploadPath);
            Path target = uploadPath.resolve(fileName);
            String svg = buildSvg(spec);
            Files.writeString(target, svg, StandardCharsets.UTF_8);
            return appBaseUrl + "/uploads/" + fileName;
        } catch (IOException e) {
            return "";
        }
    }

    private String buildSvg(VisualSpec spec) {
        return """
                <svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="0 0 64 64">
                  <defs>
                    <linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
                      <stop offset="0%%" stop-color="%s"/>
                      <stop offset="100%%" stop-color="%s"/>
                    </linearGradient>
                  </defs>
                  <rect width="64" height="64" rx="14" fill="url(#g)"/>
                  %s
                  <text x="32" y="58" text-anchor="middle" fill="#ffffff" font-family="Arial,sans-serif" font-size="7" font-weight="bold" opacity="0.92">%s</text>
                </svg>
                """.formatted(spec.colorStart(), spec.colorEnd(), spec.iconPath(), spec.label());
    }

    private record VisualSpec(String key, String colorStart, String colorEnd, String label, String iconPath) {}
}

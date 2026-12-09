package in.smitapriya.billingsoftware.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Pattern;

@Service
public class ImageResolverService {

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    public String resolveCategoryImageUrl(String categoryName, String bgColor) {
        VisualSpec spec = matchVisual(categoryName, "");
        if (bgColor != null && bgColor.matches("^#[0-9a-fA-F]{6}$") && "GENERIC".equals(spec.key())) {
            spec = new VisualSpec(
                    "CAT-" + slugify(categoryName),
                    bgColor,
                    darkenHex(bgColor),
                    shortLabel(categoryName),
                    spec.iconPath()
            );
        }
        return ensureSvgInUploads(spec);
    }

    public String resolveItemImageUrl(String itemName, String categoryName, String categoryImgUrl) {
        VisualSpec itemSpec = matchVisual(itemName, categoryName);
        if (!"GENERIC".equals(itemSpec.key())) {
            return ensureSvgInUploads(itemSpec);
        }
        if (categoryImgUrl != null && !categoryImgUrl.isBlank()) {
            return categoryImgUrl;
        }
        return resolveCategoryImageUrl(categoryName, null);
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

    private VisualSpec matchVisual(String primary, String secondary) {
        String text = ((primary != null ? primary : "") + " " + (secondary != null ? secondary : "")).toLowerCase();

        if (containsAny(text, "coffee", "espresso", "latte", "cappuccino", "arabica")) {
            return new VisualSpec("coffee", "#6f4e37", "#3b2314", "COFFEE",
                    "<path d='M18 24h22v14a11 11 0 0 1-22 0V24zm22 3h4a5 5 0 0 1 0 10h-4' fill='none' stroke='#fff' stroke-width='3' stroke-linecap='round'/><path d='M23 15c0-3 3-3 3-6M31 15c0-3 3-3 3-6' fill='none' stroke='#ffd166' stroke-width='2.5' stroke-linecap='round'/>");
        }
        if (containsAny(text, "tea", "chai", "matcha", "beverage", "juice", "soda", "drink", "water", "cola")) {
            return new VisualSpec("beverages", "#0ea5e9", "#0369a1", "DRINK",
                    "<path d='M21 18h22l-3 28H24l-3-28z' fill='none' stroke='#fff' stroke-width='3' stroke-linejoin='round'/><path d='M18 18h28M34 10l-3 8' stroke='#fde047' stroke-width='3' stroke-linecap='round'/>");
        }
        if (containsAny(text, "chocolate", "cocoa", "candy", "sweet", "dessert")) {
            return new VisualSpec("chocolate", "#7c2d12", "#431407", "CHOCO",
                    "<rect x='18' y='14' width='28' height='34' rx='3' fill='none' stroke='#fff' stroke-width='3'/><path d='M18 25h28M18 36h28M32 14v34' stroke='#fbbf24' stroke-width='2.5'/>");
        }
        if (containsAny(text, "chip", "crisp", "namkeen", "snack", "biscuit", "cookie", "popcorn", "wafer")) {
            return new VisualSpec("snacks", "#f97316", "#c2410c", "SNACK",
                    "<rect x='20' y='13' width='24' height='36' rx='4' fill='none' stroke='#fff' stroke-width='3'/><circle cx='32' cy='31' r='7' fill='#fde047'/><path d='M22 18h20M22 44h20' stroke='#fff' stroke-width='2'/>");
        }
        if (containsAny(text, "honey", "jam", "jar", "sauce", "pickle")) {
            return new VisualSpec("honey", "#d97706", "#92400e", "HONEY",
                    "<rect x='21' y='20' width='22' height='26' rx='5' fill='none' stroke='#fff' stroke-width='3'/><rect x='24' y='13' width='16' height='6' rx='2' fill='#fde047'/><path d='M25 32h14' stroke='#fde047' stroke-width='3' stroke-linecap='round'/>");
        }
        if (containsAny(text, "milk", "dairy", "cheese", "butter", "yogurt", "curd", "paneer", "ice cream")) {
            return new VisualSpec("dairy", "#3b82f6", "#1d4ed8", "DAIRY",
                    "<path d='M25 14h14l3 8v24a2 2 0 0 1-2 2H24a2 2 0 0 1-2-2V22l3-8z' fill='none' stroke='#fff' stroke-width='3'/><path d='M22 25h20' stroke='#93c5fd' stroke-width='2.5'/>");
        }
        if (containsAny(text, "bread", "bakery", "cake", "pastry", "bun", "croissant")) {
            return new VisualSpec("bakery", "#e11d48", "#9f1239", "BAKERY",
                    "<path d='M16 34c0-9 7-15 16-15s16 6 16 15v10H16V34z' fill='none' stroke='#fff' stroke-width='3'/><path d='M25 23l3 6M34 22l2 7' stroke='#fde047' stroke-width='2.5' stroke-linecap='round'/>");
        }
        if (containsAny(text, "fruit", "vegetable", "apple", "mango", "banana", "fresh", "produce", "tomato")) {
            return new VisualSpec("produce", "#16a34a", "#166534", "FRESH",
                    "<circle cx='32' cy='34' r='13' fill='none' stroke='#fff' stroke-width='3'/><path d='M32 21c0-6 6-9 10-8-1 5-5 8-10 8z' fill='#bbf7d0'/>");
        }
        if (containsAny(text, "grocery", "groceries", "rice", "flour", "wheat", "oil", "spice", "dal", "sugar", "salt", "organic")) {
            return new VisualSpec("groceries", "#10b981", "#047857", "GROCERY",
                    "<path d='M19 23h26l-2 23H21l-2-23z' fill='none' stroke='#fff' stroke-width='3'/><path d='M25 23v-4a7 7 0 0 1 14 0v4' fill='none' stroke='#fde047' stroke-width='3'/>");
        }
        if (containsAny(text, "laptop", "phone", "mobile", "electronic", "charger", "cable", "headphone", "watch", "tech")) {
            return new VisualSpec("electronics", "#6366f1", "#3730a3", "TECH",
                    "<rect x='17' y='17' width='30' height='22' rx='3' fill='none' stroke='#fff' stroke-width='3'/><path d='M14 44h36' stroke='#a5b4fc' stroke-width='3' stroke-linecap='round'/>");
        }
        if (containsAny(text, "soap", "shampoo", "cream", "lotion", "care", "cosmetic", "perfume")) {
            return new VisualSpec("personalcare", "#a855f7", "#6b21a8", "CARE",
                    "<rect x='23' y='22' width='18' height='24' rx='4' fill='none' stroke='#fff' stroke-width='3'/><path d='M32 22v-6h6M28 16h6' stroke='#f5d0fe' stroke-width='3' stroke-linecap='round'/>");
        }
        if (containsAny(text, "pen", "book", "notebook", "stationery", "paper", "pencil")) {
            return new VisualSpec("stationery", "#14b8a6", "#0f766e", "OFFICE",
                    "<rect x='20' y='14' width='24' height='34' rx='2' fill='none' stroke='#fff' stroke-width='3'/><path d='M26 23h12M26 30h12M26 37h8' stroke='#99f6e4' stroke-width='2.5' stroke-linecap='round'/>");
        }

        String label = shortLabel(primary != null && !primary.isBlank() ? primary : secondary);
        return new VisualSpec("GENERIC", "#334155", "#0f172a", label,
                "<path d='M20 22l12-7 12 7v16l-12 7-12-7V22z' fill='none' stroke='#fff' stroke-width='3'/><path d='M20 22l12 7 12-7M32 29v16' stroke='#fbbf24' stroke-width='2.5'/>");
    }

    private boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (Pattern.compile("\\b" + Pattern.quote(n) + "(?:s|es)?\\b").matcher(haystack).find()) {
                return true;
            }
        }
        return false;
    }

    private String shortLabel(String text) {
        if (text == null || text.isBlank()) return "ITEM";
        String clean = text.trim().replaceAll("[^A-Za-z0-9 ]", "").toUpperCase();
        if (clean.isEmpty()) return "ITEM";
        String[] parts = clean.split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(6, parts[0].length()));
        }
        return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase();
    }

    private String slugify(String text) {
        if (text == null || text.isBlank()) return "item";
        return text.trim().toLowerCase().replaceAll("[^a-z0-9]+", "-");
    }

    private String darkenHex(String hex) {
        return "#1e293b";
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

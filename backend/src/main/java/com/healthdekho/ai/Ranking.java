package com.healthdekho.ai;

import java.util.*;
import java.util.regex.Pattern;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.json.JsonMapper;

final class Ranking {
    private Ranking() {}
    static final ObjectMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .build();
    record Candidate(long id, String code, String type, int termMonths) {}
    record Option(String code, String type, int termMonths) {}
    record Context(String type, Integer termMonths, List<String> goalTypes, String ageBand, List<Option> candidates) {}
    // Rationale is model-written prose, so it is constrained: one plain sentence, only numbers taken from the input, no promissory wording.
    private static final Pattern RATIONALE = Pattern.compile("[A-Za-z][A-Za-z0-9 ,.;:'()&/-]{19,199}");
    private static final Pattern PROMISE = Pattern.compile(
            "\\b(?:guarantee[sd]?|guaranteed|assured|risk[- ]free|returns?|cheapest|best)\\b", Pattern.CASE_INSENSITIVE);
    record Choice(Candidate candidate, int rank, String suitability, String rationale) {}
    private record Goal(String type, Pattern words) {
        Goal(String type, String words) { this(type, Pattern.compile("\\b(?:" + words + ")\\b", Pattern.CASE_INSENSITIVE)); }
    }
    private static final List<Goal> GOALS = List.of(new Goal("TERM","term|family protection|income protection"),
            new Goal("HEALTH","health|medical coverage|hospital cover"), new Goal("SAVINGS","savings?|saving|retirement"));

    static String ageBand(int age) {
        int low = Math.max(0, age) / 10 * 10;
        return low + "-" + (low + 9);
    }

    // A rationale may only quote numbers that came from the request: term lengths (months or whole years) and the age band.
    private static boolean numbersGrounded(String sentence, Context ctx) {
        var allowed = new HashSet<Integer>();
        var terms = new ArrayList<Integer>();
        if (ctx.termMonths != null) terms.add(ctx.termMonths);
        ctx.candidates.forEach(o -> terms.add(o.termMonths));
        for (int months : terms) { allowed.add(months); if (months % 12 == 0) allowed.add(months / 12); }
        for (var part : ctx.ageBand.split("-")) allowed.add(Integer.parseInt(part));
        var digits = Pattern.compile("\\d+").matcher(sentence);
        while (digits.find()) {
            if (digits.group().length() > 4 || !allowed.contains(Integer.parseInt(digits.group()))) return false;
        }
        return true;
    }

    static Context context(RecommendationController.Input input, int age, List<Candidate> candidates) {
        // Match locally. Neither identity, DOB, exact age, nor a single substring of user text enters the prompt.
        var goals = GOALS.stream().filter(g -> input.goals() != null && g.words.matcher(input.goals()).find())
                .map(Goal::type).toList();
        return new Context(input.type(), input.preferredTermMonths(), goals, ageBand(age),
                candidates.stream().map(c -> new Option(c.code, c.type, c.termMonths)).toList());
    }

    static String serialize(Context context) {
        try { return JSON.writeValueAsString(context); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Cannot serialize rank context"); }
    }

    static final class Invalid extends RuntimeException {}

    static List<Choice> validate(String output, List<Candidate> allowed, Context ctx) {
        if (output == null || output.length() > 4096) throw new Invalid();
        JsonNode root;
        try { root = JSON.readTree(output); } catch (JsonProcessingException e) { throw new Invalid(); }
        if (root == null || !root.isObject() || root.size() != 1 || !root.path("items").isArray()) throw new Invalid();
        var items = root.get("items");
        if (items.isEmpty() || items.size() > 3) throw new Invalid();
        var result = new ArrayList<Choice>();
        var seen = new HashSet<String>();
        int position = 0;
        for (var node : items) {
            position++;
            // Structural violations mean the response is untrustworthy as a whole.
            if (!node.isObject() || node.size() != 5 || !node.path("rank").isInt()
                    || node.path("rank").intValue() != position) throw new Invalid();
            var code = node.path("code").textValue();
            var fit = node.path("suitability").textValue();
            var reason = node.path("reason").textValue();
            var text = node.path("rationale").textValue();
            var c = allowed.stream().filter(x -> x.code.equals(code)).findFirst().orElseThrow(Invalid::new);
            if (!seen.add(code) || (!"HIGH".equals(fit) && !"MEDIUM".equals(fit)) || reason == null || text == null)
                throw new Invalid();
            // The enum keeps the model's claim checkable against facts we hold. An item whose claim or sentence fails
            // is dropped rather than shown; the remaining verified items keep their relative order.
            boolean grounded = switch (reason) {
                case "TYPE_MATCH" -> c.type.equals(ctx.type);
                case "TERM_MATCH" -> Objects.equals(c.termMonths, ctx.termMonths);
                case "GOAL_MATCH" -> ctx.goalTypes.contains(c.type);
                case "ELIGIBLE" -> true;
                default -> throw new Invalid();
            };
            var sentence = text.strip();
            if (!grounded || !RATIONALE.matcher(sentence).matches() || PROMISE.matcher(sentence).find()
                    || !numbersGrounded(sentence, ctx)) continue;
            result.add(new Choice(c, result.size() + 1, fit, sentence));
        }
        if (result.isEmpty()) throw new Invalid();
        return List.copyOf(result);
    }
}

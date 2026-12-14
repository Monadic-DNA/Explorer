//! Research in Chat: the premium multi-angle pipeline. Shared by the web (lib/research-service.ts)
//! and the native apps so all three send identical prompts. Hosts make the LLM calls.
use crate::{array, text};
use serde_json::{json, Value};

pub const ANGLES: usize = 10;
/// Matched results considered for each research angle.
pub const RESULTS_PER_ANGLE: usize = 100;

fn context(v: &Value) -> &str { let c = text(v, "customization"); if c.is_empty() { "No personalization set." } else { c } }
pub(crate) fn group(n: u64) -> String {
    let digits = n.to_string();
    let mut out = String::new();
    for (i, c) in digits.chars().enumerate() { if i > 0 && (digits.len() - i) % 3 == 0 { out.push(','); } out.push(c); }
    out
}
fn risk(score: f64, level: &str, beta: bool) -> String {
    if level == "neutral" { return if beta { "baseline".into() } else { "1.0x".into() }; }
    if beta { format!("β={}{:.3} units", if score >= 0.0 { "+" } else { "" }, score) } else { format!("{score:.2}x") }
}
pub(crate) fn format_results(rows: &[Value]) -> String {
    rows.iter().enumerate().map(|(i, r)| format!(
        "{}. {} ({}):\n   - Your genotype: {}\n   - Risk allele: {}\n   - Risk score: {} ({})\n   - SNP: {}",
        i + 1, text(r, "traitName"), text(r, "studyTitle"), text(r, "userGenotype"), text(r, "riskAllele"),
        risk(r["riskScore"].as_f64().unwrap_or(1.0), text(r, "riskLevel"), text(r, "effectType") == "beta"), text(r, "riskLevel"), text(r, "matchedSnp"),
    ) + "\n   - Interpret ONLY this exact trait. Do not infer or substitute a disease, rhythm disorder, or any other phenotype from outside knowledge.").collect::<Vec<_>>().join("\n\n")
}

/// Step 1: asks the model for research angles (search keywords) for the question.
pub fn keywords_prompt(v: &Value) -> Value {
    json!({"maxTokens":150,"temperature":0.5,"messages":[
        {"role":"system","content":format!("You extract GWAS database search keywords from a user's question about their genetics.

RULES:
- Output exactly {ANGLES} keywords or short phrases, one per line, no numbering, no explanation.
- Keywords must reflect the TOPIC of the question — the biological traits, phenotypes, or mechanisms being asked about.
- Do NOT use the user's medical conditions as keywords unless the question is directly asking about those conditions.
- The user context is provided only to help you pick the most relevant angles within the question's topic. It must not redirect the keywords toward unrelated health conditions.
- Be specific. \"Bitter taste receptor TAS2R\" is better than \"taste preferences\".

EXAMPLE: If the question is \"What foods will I like?\" extract keywords about food preference genetics (taste receptors, flavor perception, olfaction, dietary patterns, food aversion). NOT about diabetes or autoimmune disease.")},
        {"role":"user","content":format!("User question: \"{}\"\n\nUser context (for prioritization only, do not redirect keywords):\n{}", text(v, "query"), context(v))}
    ]})
}
/// Parses the keyword reply into at most `ANGLES` angles, falling back to the question itself.
pub fn parse_keywords(v: &Value) -> Value {
    let mut keywords: Vec<&str> = text(v, "content").lines().map(str::trim).filter(|k| !k.is_empty()).take(ANGLES).collect();
    if keywords.is_empty() { keywords.push(text(v, "query")); }
    json!(keywords)
}
/// Step 2: a focused analysis of one angle, given the user's results most relevant to it.
pub fn angle_prompt(v: &Value) -> Value {
    let (query, keyword) = (text(v, "query"), text(v, "keyword"));
    json!({"maxTokens":350,"temperature":0.6,"messages":[
        {"role":"system","content":format!("You analyze GWAS genetic findings for a specific research angle. {}

USER CONTEXT:
{}

ORIGINAL USER QUESTION: \"{query}\"

RESEARCH ANGLE: \"{keyword}\"

GWAS FINDINGS:
{}

Write a focused 150-word analysis of what these findings mean for this user, specific to the \"{keyword}\" angle. Reference actual findings by trait name and OR/beta values. Be concrete and personalized. No disclaimers needed here.", text(v, "llmDescription"), context(v), format_results(array(&v["results"])))},
        {"role":"user","content":format!("Analyze the \"{keyword}\" angle.")}
    ]})
}
/// Step 3: synthesizes the angle analyses into the streamed answer.
pub fn synthesis_prompt(v: &Value) -> Value {
    let analyses = array(&v["analyses"]);
    let text_of = analyses.iter().map(|a| format!("**Angle: {}** ({} studies)\n{}", text(a, "keyword"), a["resultsCount"].as_u64().unwrap_or(0), text(a, "analysis"))).collect::<Vec<_>>().join("\n\n");
    json!({"maxTokens":3000,"temperature":0.7,"reasoningEffort":"medium","messages":[
        {"role":"system","content":format!("You synthesize multi-angle genetic research into a comprehensive personalized answer. {}

USER CONTEXT:
{}

Total results in user profile: {}

RESEARCH ANALYSES ({} angles):
{text_of}

Synthesize these analyses into a comprehensive answer to the user's question. Identify patterns across angles, highlight convergent findings, note what stands out given the user's context. Use the standard structure: overview, genetic landscape, personal implications, action steps. Target 600-900 words. Plain language. Complete your full response.

GWAS results show statistical associations at the population level, not deterministic outcomes. Weigh that uncertainty where it matters, but do not append a closing disclaimer or educational-purposes boilerplate: the app shows that notice once in the chat UI.

After the response, append exactly this block:

FOLLOWUP:
- [question from the user's perspective connecting a finding directly to their personal situation]
- [question digging deeper on the most impactful finding across the analyses]
- [question connecting two of the research angles or asking how they interact]", text(v, "llmDescription"), context(v), group(v["totalResults"].as_u64().unwrap_or(0)), analyses.len())},
        {"role":"user","content":text(v, "query")}
    ]})
}
/// Splits a reply into the answer and its follow-up questions, like LLMChatInline.tsx on the web.
pub fn extract(v: &Value) -> Value {
    static HEAD: std::sync::OnceLock<regex::Regex> = std::sync::OnceLock::new();
    static ITEM: std::sync::OnceLock<regex::Regex> = std::sync::OnceLock::new();
    let content = text(v, "content");
    // Models vary the marker: FOLLOWUP:, **FOLLOWUP:**, "Follow-up questions:", with dashes, bullets or numbers.
    let head = HEAD.get_or_init(|| regex::Regex::new(r"(?i)^[\s*#]*(followup|follow[\s-]*up questions?)[\s:*#]*$").unwrap());
    let item = ITEM.get_or_init(|| regex::Regex::new(r"^\s*(?:[-*•]|\d+[.)])\s+(.*)$").unwrap());
    let lines: Vec<&str> = content.lines().collect();
    let split_at = lines.iter().position(|l| head.is_match(l.trim()));
    let (answer, question_lines) = match split_at {
        Some(i) => (lines[..i].join("\n"), lines[i + 1..].to_vec()),
        None => (content.to_string(), Vec::new()),
    };
    let mut questions: Vec<String> = question_lines.iter()
        .filter_map(|l| item.captures(l).map(|c| c[1].trim().to_string()))
        .filter(|q| !q.is_empty()).collect();
    // A bare list of questions under the heading counts too.
    if questions.is_empty() {
        questions = question_lines.iter().map(|l| l.trim().to_string()).filter(|q| !q.is_empty()).collect();
    }
    json!({"answer":answer.trim(),"questions":questions})
}
/// How the selected model is described in prompts; matches getLLMDescription in lib/llm-client.ts.
pub fn description(v: &Value) -> Value {
    let config = crate::llm::config(v);
    let id = text(&config, "identifier");
    json!(match text(&config, "provider") {
        "ollama" => format!("🖥️ Using local Ollama ({id}) at {}:{}", if text(v, "ollamaAddress").is_empty() { "localhost" } else { text(v, "ollamaAddress") }, v["ollamaPort"].as_u64().filter(|p| *p > 0).unwrap_or(11434)),
        "huggingface" => format!("☁️ Using HuggingFace Router ({id})"),
        _ => format!("🛡️ Powered by Nillion nilAI using {id} in TEE (Trusted Execution Environment)"),
    })
}

/// Regular DNA Chat, as in LLMChatInline.tsx on the web. The first question gets the detailed prompt with the
/// user's most relevant results; follow-ups get the conversational prompt and the conversation so far.
pub const CHAT_RESULTS: usize = 500;
/// Explains one matched result in plain language, with the user's most related results as context.
/// Web parity: app/components/LLMCommentaryModal.tsx builds the same counselor prompt.
pub fn commentary_prompt(v: &Value) -> Value {
    let current = &v["result"];
    let beta = text(current, "effectType") == "beta";
    // Study quality from the stored row, so the interpretation is tempered by the evidence.
    let sample = text(current, "sampleSize");
    let replication = text(current, "replicationSampleSize");
    let pvalue = text(current, "pValue");
    let size_note = match crate::quality::sample_size(sample) {
        Some(n) if n < 5000.0 => " (SMALL STUDY - interpret with caution)",
        Some(n) if n < 50000.0 => " (medium study)",
        Some(_) => " (large, well-powered study)",
        None => "",
    };
    let p_note = match crate::quality::p_value(pvalue) {
        Some(p) if p > 5e-8 => " (NOT genome-wide significant - findings are suggestive only)",
        Some(_) => " (genome-wide significant)",
        None => "",
    };
    let ancestry_note = if sample.to_lowercase().contains("european") { " (mostly European ancestry participants - may not generalize to other ancestries)" } else { "" };
    let quality = format!(
        "STUDY QUALITY (USE THESE TO TEMPER YOUR INTERPRETATION):\n- Sample size: {}{sample}{size_note}{ancestry_note}\n- Replication: {}\n- P-value: {}{pvalue}{p_note}\n- Mapped gene(s): {}\n\nCRITICAL: You MUST acknowledge these study limitations in your commentary. If the sample size is small, ancestry is limited, or replication is lacking, explicitly say this reduces confidence in the findings.",
        if sample.is_empty() { "Not reported" } else { "" },
        if replication.is_empty() { "Replication not reported" } else { replication },
        if pvalue.is_empty() { "Not reported" } else { "" },
        text(current, "mappedGene"),
    );
    let customization = context(v);
    let type_uncertain = text(current,"effectType").eq_ignore_ascii_case("OR") && ["","na","nr","null","none","not reported","not available"].contains(&text(current,"confidenceInterval").trim().to_lowercase().as_str());
    let effect_type = if type_uncertain { "unresolved: the stored row uses the catalog's OR fallback, but the confidence interval or source unit is unavailable. Do not present beta or OR as confirmed; mention this metadata limitation and follow the source only if it explicitly identifies the effect type." } else { text(current,"effectType") };
    json!({"maxTokens":1200,"temperature":0.3,"reasoningEffort":"low","messages":[
        {"role":"system","content":"You explain genetic associations in plain language. Lead with the user's actual result, interpret the specific trait accurately, and state material limitations briefly."},
        {"role":"user","content":format!("You are providing educational commentary on a single GWAS (Genome-Wide Association Study) result.

{quality}

USER BACKGROUND (CONFIDENTIAL - USE ONLY WHERE RELEVANT TO THIS TRAIT):
{customization}

CURRENT RESULT TO ANALYZE:
Trait: {}
Study: {}
Your genotype: {}
Reported risk allele: {}
Reported effect size: {}
Effect type: {}
Genotype-adjusted result: {} ({})
Matched SNP: {}

OTHER SAVED RESULTS MOST RELATED TO THIS TRAIT, FOR CONTEXT:
{}

Respond in three short sections:
1. Your result: lead with the direction of the finding in everyday language and connect it to the user's genotype. Explain the effect once. If the scale is unknown, do not infer magnitude or convert to clinical units. Use the supplied effect type exactly. Never call an odds ratio a beta, imply an absolute protein concentration from an odds ratio, or silently replace the catalog's type with your own assumption. Distinguish per-allele effects from the genotype-adjusted score, without treating that score as a direct measurement of the user's own protein or phenotype.
2. Health and everyday implications: explain the trait's biological role and what this finding could mean for the user's health, diet, exercise, or lifestyle. For visible phenotypes such as eye color, address that phenotype directly and distinguish an exact color from an association with a directional scale; never guess a categorical phenotype. For a plasma protein measurement, distinguish the circulating protein measured by the study from the protein's role inside cells, mitochondrial function, symptoms, and clinical diagnoses. A changed genetic association with a blood-protein level cannot by itself establish a change in cellular energy, fitness, or disease risk. Give one concrete, trait-specific takeaway the reader can use. Explain a useful comparison, an everyday observation, or how to read a relevant measurement. Separate established background from what this variant predicts. For LDL cholesterol, for example, explain how to find LDL-C on a lipid panel and why the study coefficient cannot be added to that number when the scale is unknown. Use this example only for LDL cholesterol. Do not prescribe changes based on a single variant or list unsupported interventions. Include related saved results only when they genuinely strengthen this interpretation.
3. Study context and limitations: In one or two sentences, use study size, replication, significance and ancestry to explain confidence. Distinguish statistical significance from practical impact. Do not repeat earlier caveats. Preserve missing fields as unknown rather than filling them in from unrelated knowledge.

Use plain Markdown and ordinary symbols such as β, never LaTeX or $-delimited math. Keep the answer concise, about 120-180 words. Avoid generic surveys of genetics, unrelated medical conditions, and irrelevant health or lifestyle advice. Use one short, trait-appropriate educational association caveat instead of a list of generic medical disclaimers. Never present a genetic association as a measured or guaranteed personal phenotype.",
            text(current, "traitName"), text(current, "studyTitle"), text(current, "userGenotype"), text(current, "riskAllele"),
            text(current, "effectSize"), effect_type, risk(current["riskScore"].as_f64().unwrap_or(1.0), level_of(current), beta), level_of(current), text(current, "matchedSnp"),
            format_results(array(&v["results"])))}
    ]})
}
fn level_of(r: &Value) -> &str { text(r, "riskLevel") }
pub fn chat_prompt(v: &Value) -> Value {
    static TEMPLATES: std::sync::OnceLock<Value> = std::sync::OnceLock::new();
    let t = TEMPLATES.get_or_init(|| serde_json::from_str(include_str!("../data/chat-prompts.json")).unwrap());
    let history = array(&v["history"]);
    let fill = |template: &str, pairs: &[(&str, String)]| pairs.iter().fold(template.to_string(), |out, (k, val)| out.replace(&format!("{{{{{k}}}}}"), val));
    let description = text(v, "llmDescription").to_string();
    let attachment_guidance = if text(v, "query").contains("Attached document") {
        "ATTACHED DOCUMENTS ARE THE PRIMARY SUBJECT:\n- Start with the actual measured values, flags, dates, and changes in the attached documents. Organize the answer around those observations.\n- Use genetic findings only where they help interpret a specific measurement or trend in the attachments. Genetics is supporting context, not the main topic.\n- Do not include a broad survey of unrelated genetic findings, aging markers, mitochondrial traits, or other conditions not needed to explain the attachments.\n- If none of the supplied genetic results bear on an attached measurement, say so and keep that part of the interpretation non-genetic.\n- For attachment questions, replace the genetic-landscape structure below with: (1) What the document shows, (2) Item-by-item interpretation, (3) Genetics that help explain these measurements, (4) Follow-up and monitoring. Keep the document interpretation longer than the genetics section."
    } else { "" };
    let mut messages = Vec::new();
    if history.is_empty() {
        let rows = array(&v["results"]);
        let summary = text(v, "summary");
        let user_context = if summary.is_empty() { String::new() } else { fill(text(t, "userContext"), &[("summary", summary.into())]) };
        messages.push(json!({"role":"system","content":fill(text(t, "first"), &[("llmDescription", description), ("totalResults", group(v["totalResults"].as_u64().unwrap_or(0))), ("resultCount", rows.len().to_string()), ("userContext", user_context), ("contextResults", format_results(rows)), ("query", text(v, "query").into()), ("attachmentGuidance", attachment_guidance.into())])}));
    } else {
        messages.push(json!({"role":"system","content":fill(text(t, "followup"), &[("llmDescription", description)])}));
        for m in history.iter().filter(|m| text(m, "role") != "system") { messages.push(json!({"role":text(m, "role"),"content":text(m, "content")})); }
    }
    messages.push(json!({"role":"user","content":text(v,"query")}));
    json!({"maxTokens":5000,"temperature":0.7,"reasoningEffort":"medium","messages":messages})
}

#[cfg(test)]
mod tests {
    use super::commentary_prompt;
    use serde_json::json;

    #[test]
    fn commentary_leads_with_the_result_and_bounds_categorical_phenotypes() {
        let input=json!({
            "result":{
                "traitName":"Eye color","studyTitle":"Eye color GWAS","userGenotype":"AA",
                "riskAllele":"A","effectType":"beta","effectSize":"-0.4","riskScore":-0.8,
                "riskLevel":"decreased","matchedSnp":"rs-test","sampleSize":"195000 European",
                "replicationSampleSize":"","pValue":"1e-100","mappedGene":"HERC2"
            },
            "results":[],"customization":"","accessions":[]
        });
        let prompt=commentary_prompt(&input);
        let instruction=prompt["messages"][1]["content"].as_str().unwrap();
        assert_eq!(prompt["temperature"],0.3);
        assert!(instruction.contains("lead with the direction of the finding in everyday language"));
        assert!(instruction.contains("visible phenotypes such as eye color"));
        assert!(instruction.contains("health, diet, exercise, or lifestyle"));
        assert!(instruction.contains("plasma protein measurement"));
        assert!(instruction.contains("cellular energy, fitness, or disease risk"));
        assert!(instruction.contains("one concrete, trait-specific takeaway"));
        assert!(instruction.contains("do not infer magnitude or convert to clinical units"));
        assert!(instruction.contains("Do not repeat earlier caveats"));
        assert!(instruction.contains("Genotype-adjusted result"));
        assert!(instruction.contains("Never call an odds ratio a beta"));
        assert!(!instruction.contains("IMPORTANT DISCLAIMERS"));
        assert!(instruction.contains("about 120-180 words"));
        assert!(instruction.contains("plain Markdown"));
        let mut ambiguous=input;
        ambiguous["result"]["effectType"]="OR".into();
        ambiguous["result"]["confidenceInterval"]="".into();
        let uncertain=commentary_prompt(&ambiguous);
        assert!(uncertain["messages"][1]["content"].as_str().unwrap().contains("unresolved: the stored row uses the catalog's OR fallback"));
    }
}

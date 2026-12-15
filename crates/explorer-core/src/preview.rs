use crate::{array, reports::rules, risk::float, text};
use serde_json::{json, Value};
use std::collections::{HashMap, HashSet};
fn category(r: &Value) -> (&'static str, &'static str) {
    let s = format!(
        "{} {} {}",
        text(r, "traitName"),
        text(r, "studyTitle"),
        text(r, "mappedGene")
    )
    .to_lowercase();
    for c in array(&rules()["previewCategories"]) {
        if array(&c["keywords"])
            .iter()
            .any(|k| s.contains(k.as_str().unwrap_or("")))
        {
            return (text(c, "id"), text(c, "label"));
        }
    }
    ("other", "other traits")
}
pub fn classify(r: &Value) -> Value {
    let (id, label) = category(r);
    json!({"id":id,"label":label})
}
fn interest(r: &Value) -> f64 {
    let score = r["riskScore"].as_f64().unwrap_or(0.0);
    let effect = if text(r, "effectType") == "beta" {
        (score.abs() * 4.0).min(2.5)
    } else if score <= 0.0 || score > 50.0 {
        0.0
    } else {
        score.ln().abs().min(2.5)
    };
    let mlog = float(&text(r, "pValueMlog").replace(',', "")).unwrap_or(0.0) / 10.0;
    static RE: std::sync::OnceLock<regex::Regex> = std::sync::OnceLock::new();
    let sample = format!(
        "{} {}",
        text(r, "sampleSize"),
        text(r, "replicationSampleSize")
    );
    let largest = RE
        .get_or_init(|| regex::Regex::new(r"\d[\d,]*").unwrap())
        .find_iter(&sample)
        .filter_map(|m| m.as_str().replace(',', "").parse::<u64>().ok())
        .max()
        .unwrap_or(0);
    let evidence = mlog.min(1.5)
        + if largest >= 100000 {
            1.0
        } else if largest >= 10000 {
            0.6
        } else {
            0.0
        }
        + if !text(r, "replicationSampleSize").is_empty() {
            0.4
        } else {
            0.0
        };
    effect
        + evidence
        + match category(r).0 {
            "other" => 0.0,
            "appearance" => 0.25,
            "cardiometabolic" | "immune" | "medication" => 1.0,
            _ => 0.75,
        }
}
fn normalized(r: &Value) -> String {
    static PARENS: std::sync::OnceLock<regex::Regex> = std::sync::OnceLock::new();
    let name = text(r, "traitName").to_lowercase();
    let name = PARENS
        .get_or_init(|| regex::Regex::new(r"\([^)]*\)").unwrap())
        .replace_all(&name, " ");
    let name = name.replace(|c: char| !c.is_ascii_alphanumeric(), " ");
    let stop = [
        "stage",
        "type",
        "disease",
        "disorder",
        "condition",
        "measurement",
        "self",
        "reported",
        "adjusted",
        "male",
        "female",
        "men",
        "women",
    ];
    name.split_whitespace()
        .filter(|w| w.len() > 2 && !stop.contains(w))
        .collect::<Vec<_>>()
        .join(" ")
}
fn priority(r: &Value) -> u8 {
    match category(r).0 {
        "cardiometabolic" => 0,
        "medication" => 1,
        "immune" => 2,
        "sleep_energy" => 3,
        "reproductive" => 4,
        "brain_behavior" => 5,
        "body_composition" => 6,
        "appearance" => 7,
        _ => 8,
    }
}
pub fn select(v: &Value) -> Value {
    let limit = v["limit"].as_u64().unwrap_or(12) as usize;
    if limit == 0 {
        return json!([]);
    }
    let mut sorted = array(&v["results"]).to_vec();
    sorted.sort_by(|a, b| interest(b).total_cmp(&interest(a)));
    let mut selected = Vec::new();
    let mut seen = HashSet::new();
    let mut counts: HashMap<&str, usize> = HashMap::new();
    for r in sorted {
        let name = normalized(&r);
        if !name.is_empty() && seen.contains(&name) {
            continue;
        }
        let cat = category(&r).0;
        let cap = if cat == "other" { 2 } else { 3 };
        if counts.get(cat).copied().unwrap_or(0) >= cap {
            continue;
        }
        if !name.is_empty() {
            seen.insert(name);
        }
        *counts.entry(cat).or_default() += 1;
        selected.push(r);
        if selected.len() >= limit {
            break;
        }
    }
    selected.sort_by(|a, b| {
        priority(a)
            .cmp(&priority(b))
            .then_with(|| interest(b).total_cmp(&interest(a)))
    });
    json!(selected)
}
/// The Home dashboard: every category with its match count, most frequent first.
pub fn category_counts(rows: &[Value]) -> Value {
    let mut counts: Vec<(&str, &str, usize)> = Vec::new();
    for r in rows {
        let (id, label) = category(r);
        if let Some(entry) = counts.iter_mut().find(|(i, _, _)| *i == id) {
            entry.2 += 1;
        } else {
            counts.push((id, label, 1));
        }
    }
    // The uncategorized bucket is a fallback, never the headline: it sorts last regardless of size.
    counts.sort_by(|a, b| (a.0 == "other").cmp(&(b.0 == "other")).then_with(|| b.2.cmp(&a.2)));
    json!(counts.into_iter().map(|(id, label, count)| json!({"id":id,"label":label,"count":count})).collect::<Vec<_>>())
}
pub fn insight(v: &Value) -> Value {
    let rows = array(v);
    let mut counts: Vec<(&str, usize)> = Vec::new();
    for r in rows {
        let label = category(r).1;
        if let Some((_, n)) = counts.iter_mut().find(|(l, _)| *l == label) {
            *n += 1
        } else {
            counts.push((label, 1));
        }
    }
    counts.sort_by(|a, b| b.1.cmp(&a.1));
    counts.truncate(3);
    let themes = counts
        .iter()
        .map(|(label, count)| json!({"label":label,"count":count}))
        .collect::<Vec<_>>();
    let mut standout = rows
        .iter()
        .filter(|r| text(r, "riskLevel") != "neutral")
        .collect::<Vec<_>>();
    standout.sort_by(|a, b| interest(b).total_cmp(&interest(a)));
    json!({"themes":themes,"standout":standout.first().copied().or_else(||rows.first()),"protectiveCount":rows.iter().filter(|r|text(r,"riskLevel")=="decreased").count(),"elevatedCount":rows.iter().filter(|r|text(r,"riskLevel")=="increased").count(),"headline":if counts.is_empty(){"Your first matches are ready to explore.".to_string()}else{format!("Your first matches point to {}.",counts.iter().map(|(l,_)|*l).collect::<Vec<_>>().join(", "))}})
}

fn card_category(r: &Value) -> &'static str {
    let name = text(r, "traitName").to_lowercase();
    let words = name.split(|c: char| !c.is_alphanumeric());
    if words.clone().any(|w| matches!(w, "ldl" | "hdl" | "vldl")) {
        return "cardiometabolic";
    }
    if name.contains("reaction time") {
        return "brain_behavior";
    }
    if name.contains("coffee") || name.contains("food intake") {
        return "nutrition";
    }
    for keyword_source in [
        &name,
        &text(r, "studyTitle").to_lowercase(),
        &text(r, "mappedGene").to_lowercase(),
    ] {
        for c in array(&rules()["previewCategories"]) {
            if array(&c["keywords"])
                .iter()
                .filter_map(Value::as_str)
                .any(|k| k != "response" && keyword_source.contains(k))
            {
                return text(c, "id");
            }
        }
    }
    "other"
}

pub fn trait_card(input: &Value) -> Value {
    let r = &input["result"];
    let id = card_category(r);
    let label = match id {
        "cardiometabolic" => "Heart & metabolism",
        "brain_behavior" => "Brain & behavior",
        "sleep_energy" => "Sleep & energy",
        "body_composition" => "Body composition",
        "immune" => "Immunity",
        "appearance" => "Appearance",
        "medication" => "Medication response",
        "reproductive" => "Reproductive health",
        "nutrition" => "Nutrition",
        _ => "Genetic trait",
    };
    let beta = text(r, "effectType").eq_ignore_ascii_case("beta");
    let unknown = input["uncertain"] == true;
    let name = text(r, "traitName").trim().to_lowercase();
    let pressure = matches!(name.as_str(), "blood pressure" | "systolic blood pressure" | "diastolic blood pressure");
    let headline = match (unknown, beta, text(r, "riskLevel")) {
        (true, _, _) => "The study reports a genetic association",
        (_, true, "increased") if pressure => "Linked to higher blood pressure",
        (_, true, "decreased") if pressure => "Linked to lower blood pressure",
        (_, true, "increased") => "Linked to a higher value on the study scale",
        (_, true, "decreased") => "Linked to a lower value on the study scale",
        (_, false, "increased") => "Linked to higher odds of this trait",
        (_, false, "decreased") => "Linked to lower odds of this trait",
        (_, _, "neutral") => "Near the study reference for this variant",
        _ => "Direction unavailable",
    };
    let explanation = if unknown {
        "The catalog does not confirm the effect type, so the score cannot be interpreted as a change in odds or a measured amount."
    } else if beta {
        "Beta (β) estimates a shift on the study’s scale for your genotype. The scale can use standardized units, so the number may differ from units on a lab report."
    } else {
        "The odds ratio (OR) compares estimated odds for your genotype with the reference. An OR of 1 means equal odds. It does not give your personal probability."
    };
    let evidence = crate::quality::evidence(r);
    json!({"category":id,"label":label,"headline":headline,"explanation":explanation,
        "evidence":evidence["label"],
        "guide":"Your genotype shows the DNA letters found at this variant. The reported effect allele is the version the study counted. The evidence label reflects statistical significance, sample size and replication information. It does not measure the size of your effect."})
}

#[test]
fn card_uses_trait_first_and_respects_uncertain_effects() {
    let mut input = json!({"result":{"traitName":"LDL","studyTitle":"Sleep and weight","riskLevel":"increased","effectType":"beta"}});
    let card = trait_card(&input);
    assert_eq!(card["category"], "cardiometabolic");
    assert!(text(&card, "headline").contains("higher value"));
    input["result"]["traitName"] = json!("Reaction time");
    input["uncertain"] = json!(true);
    let card = trait_card(&input);
    assert_eq!(card["category"], "brain_behavior");
    assert!(!text(&card, "headline").contains("higher"));
    assert_eq!(card_category(&json!({"traitName":"Unknown"})), "other");
}

/// Only fixed copy leaves this function. The optional exact trait label is
/// controlled separately in the native preview, never inferred from a genotype.
pub fn discovery_caption(name: &str) -> &'static str {
    let name = name.to_lowercase();
    let words = name.split(|c: char| !c.is_alphabetic()).collect::<Vec<_>>();
    let has = |terms: &[&str]| terms.iter().any(|term| words.contains(term));
    if has(&["coffee", "caffeine"]) {
        "I went looking for clues about my morning coffee in my DNA."
    } else if has(&["chronotype", "morningness", "eveningness"]) {
        "Early bird or night owl? I took that question to my DNA."
    } else if has(&["sleep", "napping", "nap"]) {
        "I found a little bedtime reading in my DNA."
    } else if has(&["freckles", "freckling"]) {
        "My latest DNA rabbit hole? The science of freckles."
    } else if has(&["taste", "bitter", "sweetness", "cilantro"]) {
        "What shapes my taste buds? I found a clue in my DNA."
    } else if has(&["hair"]) && has(&["color", "colour", "curl", "texture"]) {
        "Today I went looking for the story behind my hair in my DNA."
    } else if has(&["walking", "exercise", "fitness"]) {
        "My latest DNA detour took me into the science of movement."
    } else if has(&["music", "musical", "rhythm"]) {
        "I followed the beat all the way to my DNA."
    } else if has(&["eye"]) && has(&["color", "colour"]) {
        "I took a closer look at the genetics of eye color."
    } else {
        "I opened my DNA results and found a new question to explore."
    }
}

/// Build a new allowlisted payload rather than passing a result to the image renderer.
pub fn discovery_card(input: &Value) -> Value {
    let r = &input["result"];
    let name = text(r, "traitName").split_whitespace().collect::<Vec<_>>().join(" ");
    let format = text(input, "format");
    let personal = matches!(format, "My discovery" | "The science") && input["consent"] == true;
    let lower = name.to_lowercase();
    let coffee = lower.split_whitespace().any(|word| matches!(word,"coffee" | "caffeine"));
    let mut card = json!({"caption":discovery_caption(&name),"art":if coffee {"dial_coffee"} else {"dial_traits"}});
    if !personal {
        if format == "Just for fun" && input["includeName"] == true {
            card["title"] = json!(name);
        }
        return card;
    }
    let detail = trait_card(input);
    let art = match text(&detail, "category") {
        _ if coffee => "dial_coffee",
        _ if lower.contains("sleep") || lower.contains("chronotype") => "home_sleep",
        "sleep_energy" => "home_sleep",
        "nutrition" => "home_nutrition",
        "appearance" => "home_appearance",
        "brain_behavior" => "home_mind",
        "body_composition" => "dial_fitness",
        "cardiometabolic" => "dial_health",
        "immune" => "dial_skin",
        "reproductive" => "dial_you",
        _ => "dial_matches",
    };
    let beta = text(r,"effectType").eq_ignore_ascii_case("beta");
    let known = input["uncertain"] != true && (beta || text(r,"effectType").eq_ignore_ascii_case("OR"));
    let measured = match lower.as_str() {
        "coffee intake" | "coffee consumption" | "coffee intake (cups per day)" => Some(("higher","lower","coffee intake")),
        "caffeine intake" | "caffeine consumption" => Some(("higher","lower","caffeine intake")),
        "sleep duration" | "sleep duration (hours)" => Some(("longer","shorter","sleep")),
        "walking pace" => Some(("faster","slower","walking pace")),
        "grip strength" => Some(("stronger","weaker","grip strength")),
        _ => None,
    };
    let direction = text(r,"riskLevel");
    let finding = match (known, direction) {
        (true,"increased" | "decreased") if beta && measured.is_some() => {
            let (higher,lower,trait_name) = measured.unwrap();
            let adjective = if direction == "increased" {higher} else {lower};
            format!("I carry a variant linked to {adjective} {trait_name} in this study.")
        }
        (true,"increased" | "decreased") => format!("My DNA matches a variant {}.", text(&detail,"headline").to_lowercase()),
        (true,"neutral") => "My result is close to the study reference for this variant.".to_string(),
        _ => "My DNA matches a variant in this study. The direction of its effect is unclear.".to_string(),
    };
    let fact = if coffee {
        "A cup of decaf still counts as coffee. Counting cups and measuring caffeine answer different questions."
    } else if lower.contains("sleep") || lower.contains("chronotype") {
        "Two people can both sleep eight hours and have very different body clocks. Timing and duration are separate traits."
    } else if lower.contains("walking pace") {
        "People walking at the same speed can take different numbers of steps. Stride length matters too."
    } else if lower.contains("grip strength") {
        "Researchers can measure grip in each hand separately and compare the two results."
    } else if !known {
        "A study can link a variant to a trait without showing that it causes the trait."
    } else if beta {
        "The study scale can use standardized units, so a change of one unit may differ from a lab measurement."
    } else {
        "An odds ratio compares two groups. It can’t tell me my personal probability."
    };
    card = json!({"title":name,"caption":finding,"fact":fact,"art":art});
    if format == "The science" {
        let mut stats = Vec::new();
        let accession = text(r,"gwasId").trim();
        if accession.strip_prefix("GCST").is_some_and(|v| (1..=14).contains(&v.len()) && v.bytes().all(|b| b.is_ascii_digit())) {
            stats.push(accession.to_string());
        } else {
            stats.push("Study ID unavailable".into());
        }
        if known {
            if let Some(n) = text(r,"effectSize").trim().parse::<f64>().ok().filter(|n| n.is_finite() && (beta || *n > 0.0)) {
                stats.push(format!("{} {n} per allele", if beta {"β"} else {"OR"}));
            }
        }
        let raw = text(r,"pValue").trim();
        if let Some(p) = crate::quality::p_value(raw).filter(|p| *p > 0.0 && *p <= 1.0) {
            stats.push(format!("p {} {p:.2e}", if raw.starts_with('<') {"<"} else {"="}));
        }
        card["science"] = json!(stats.join("  ·  "));
        card["evidence"] = detail["evidence"].clone();
    }
    card
}

#[test]
fn postcard_disclosure_is_explicit_and_limited() {
    let mut input=json!({"format":"The science","result":{"traitName":"Coffee intake","effectType":"beta",
        "effectSize":"0.12","riskLevel":"increased","gwasId":"GCST123","pValue":"1E-9","matchedSnp":"PRIVATE","userGenotype":"PRIVATE"}});
    assert!(discovery_card(&input)["title"].is_null());
    input["consent"]=json!(true);
    let card=discovery_card(&input);
    assert!(!card.to_string().contains("PRIVATE"));
    assert!(text(&card,"science").contains("GCST123"));
    assert!(text(&card,"science").contains("0.12"));
    assert!(text(&card,"caption").contains("higher coffee intake"));
    input["uncertain"]=json!(true);
    assert!(!text(&discovery_card(&input),"science").contains("0.12"));
    input["format"]=json!("My discovery");
    assert!(discovery_card(&input)["science"].is_null());
    input["format"]=json!("Just for fun");
    assert!(discovery_card(&input)["title"].is_null());
}

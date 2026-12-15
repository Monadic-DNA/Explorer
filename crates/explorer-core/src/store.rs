//! Encrypted on-device store for the native apps (docs/native-data-store.md).
//! SQLCipher encrypts every page; hosts pass a hardware-wrapped local key and
//! read results a page at a time instead of holding them in memory.
use crate::{analysis, array, genotype, results, text};
use rusqlite::{params, Connection, OptionalExtension};
use serde_json::{json, Map, Value};
use std::collections::HashMap;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Mutex, MutexGuard, OnceLock};
use zeroize::Zeroizing;

const SCHEMA: &str = "
CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS genotypes (rsid TEXT PRIMARY KEY, call TEXT NOT NULL) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS results (
  study_id INTEGER PRIMARY KEY,
  source TEXT NOT NULL,
  trait TEXT NOT NULL, risk_level TEXT NOT NULL, effect_type TEXT NOT NULL,
  effect_rank REAL NOT NULL, p_mlog REAL, risk_score REAL NOT NULL,
  row TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS results_trait ON results(trait COLLATE NOCASE);
CREATE INDEX IF NOT EXISTS results_level ON results(risk_level);
CREATE INDEX IF NOT EXISTS results_effect ON results(effect_rank DESC);
CREATE INDEX IF NOT EXISTS results_p ON results(p_mlog DESC);
-- Personal collections are local to this encrypted vault. A catalog ID can be reassigned.
CREATE TABLE IF NOT EXISTS trait_notes (id INTEGER PRIMARY KEY, trait_name TEXT NOT NULL, accession TEXT NOT NULL, body TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS favorites (id INTEGER PRIMARY KEY, trait_name TEXT NOT NULL, accession TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS journal (day INTEGER PRIMARY KEY, id INTEGER NOT NULL, trait_name TEXT NOT NULL, accession TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS customization (field TEXT PRIMARY KEY, value TEXT NOT NULL, updated_at INTEGER NOT NULL, device TEXT NOT NULL);
-- App Store report passes (iOS): a credit per verified purchase and a separate row per use, so merging
-- devices that each used a pass offline keeps both uses. Unused passes = credits - uses per report type.
CREATE TABLE IF NOT EXISTS report_passes (transaction_id TEXT PRIMARY KEY, report_type TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS report_pass_uses (use_id TEXT PRIMARY KEY, report_type TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS sync_state (record TEXT PRIMARY KEY, revision INTEGER NOT NULL DEFAULT 0, version INTEGER NOT NULL DEFAULT 0, synced_version INTEGER NOT NULL DEFAULT 0, hash TEXT);
";
// The `context` customization entry is stored as a field under this name.
pub(crate) const CONTEXT: &str = "\u{0}context";

pub(crate) struct Store {
    pub(crate) conn: Connection,
    /// Loaded only while Run all needs every genotype; released when the run ends.
    genotypes: Option<HashMap<String, Value>>,
}

static STORES: OnceLock<Mutex<HashMap<u64, Store>>> = OnceLock::new();
static NEXT_ID: AtomicU64 = AtomicU64::new(1);
fn stores() -> MutexGuard<'static, HashMap<u64, Store>> {
    STORES.get_or_init(Default::default).lock().unwrap_or_else(|e| e.into_inner())
}
pub(crate) fn with<R>(handle: u64, f: impl FnOnce(&mut Store) -> Result<R, String>) -> Result<R, String> {
    f(stores().get_mut(&handle).ok_or("Your saved data is locked")?)
}
pub(crate) fn sql(error: rusqlite::Error) -> String {
    format!("Saved data error: {error}")
}
pub(crate) fn now_ms() -> i64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis() as i64).unwrap_or(0)
}
pub(crate) fn random<const N: usize>() -> Result<[u8; N], String> {
    let mut bytes = [0u8; N];
    getrandom::fill(&mut bytes).map_err(|_| "Secure random numbers are unavailable")?;
    Ok(bytes)
}
pub(crate) use crate::sync_auth::hex;

pub(crate) fn meta(conn: &Connection, key: &str) -> Result<Option<String>, String> {
    conn.query_row("SELECT value FROM meta WHERE key=?1", [key], |r| r.get(0)).optional().map_err(sql)
}
pub(crate) fn set_meta(conn: &Connection, key: &str, value: &str) -> Result<(), String> {
    conn.execute("INSERT INTO meta(key,value) VALUES(?1,?2) ON CONFLICT(key) DO UPDATE SET value=excluded.value", [key, value]).map(|_| ()).map_err(sql)
}
/// Records a local change to a synced record; sync uploads records whose version is ahead of what it last sent.
pub(crate) fn touch(conn: &Connection, record: &str) -> Result<(), String> {
    conn.execute("INSERT INTO sync_state(record,version) VALUES(?1,1) ON CONFLICT(record) DO UPDATE SET version=version+1", [record]).map(|_| ()).map_err(sql)
}

/// Opens (creating if needed) the encrypted database with the device's 32-byte local key.
pub fn open(path: &str, key: &[u8]) -> Result<Value, String> {
    let db_key = crate::vault::domain_key(key, b"monadic-dna/explorer/store/v1")?;
    let conn = Connection::open(path).map_err(sql)?;
    // A raw SQLCipher key skips its passphrase KDF; the local key is already random and hardware-wrapped.
    let pragma = Zeroizing::new(format!("PRAGMA key = \"x'{}'\";", hex(&db_key)));
    conn.execute_batch(&pragma).map_err(sql)?;
    conn.query_row("SELECT count(*) FROM sqlite_master", [], |r| r.get::<_, i64>(0)).map_err(|_| "Saved data could not be opened with this device's key")?;
    conn.execute_batch("PRAGMA journal_mode=WAL; PRAGMA synchronous=NORMAL;").map_err(sql)?;
    conn.execute_batch(SCHEMA).map_err(sql)?;
    if meta(&conn, "schema")?.is_none() {
        set_meta(&conn, "schema", "1")?;
        set_meta(&conn, "device", &hex(&random::<16>()?))?;
    }
    let handle = NEXT_ID.fetch_add(1, Ordering::Relaxed);
    let store = Store { conn, genotypes: None };
    let metadata = metadata(&store)?;
    stores().insert(handle, store);
    Ok(json!({"handle":handle,"metadata":metadata}))
}
pub fn close(handle: u64) {
    if let Some(mut store) = stores().remove(&handle) {
        release_genotypes(&mut store);
        // Release SQLite's page cache before the connection closes.
        let _ = store.conn.execute_batch("PRAGMA shrink_memory;");
    }
}

pub(crate) fn metadata(store: &Store) -> Result<Value, String> {
    let count: i64 = store.conn.query_row("SELECT count(*) FROM genotypes", [], |r| r.get(0)).map_err(sql)?;
    let mut value = json!({"count":count});
    for key in ["detectedFormat", "fileHash", "fileName", "catalogVersion"] {
        if let Some(v) = meta(&store.conn, key)? { value[key] = json!(v); }
    }
    Ok(value)
}

/// Replaces the stored genotypes with a newly imported DNA file and clears results computed from the old one.
pub fn import_genotype(handle: u64, bytes: Vec<u8>, file_name: &str) -> Result<Value, String> {
    let content = Zeroizing::new(crate::files::decode_bytes(bytes)?);
    let mut parsed = genotype::parse_mode(&content, "", true);
    if parsed["success"] != true { return Err(text(&parsed, "error").into()); }
    let Value::Object(genotypes) = parsed["genotypes"].take() else { return Err("Invalid parsed genotypes".into()) };
    let hash = crate::crypto::file_hash(&content);
    with(handle, |store| {
        let tx = store.conn.transaction().map_err(sql)?;
        if meta(&tx, "fileHash")?.as_deref() != Some(hash.as_str()) {
            tx.execute_batch("DELETE FROM favorites; DELETE FROM journal; DELETE FROM trait_notes; DELETE FROM meta WHERE key='dna_story';").map_err(sql)?;
        }
        tx.execute("DELETE FROM genotypes", []).map_err(sql)?;
        {
            let mut insert = tx.prepare("INSERT OR REPLACE INTO genotypes(rsid,call) VALUES(?1,?2)").map_err(sql)?;
            for (rsid, call) in &genotypes { insert.execute(params![rsid, call.as_str().unwrap_or("")]).map_err(sql)?; }
        }
        tx.execute("DELETE FROM results WHERE source='catalog'", []).map_err(sql)?;
        for (key, value) in [("detectedFormat", text(&parsed, "detectedFormat")), ("fileHash", hash.as_str()), ("fileName", file_name), ("importedAt", &now_ms().to_string())] {
            set_meta(&tx, key, value)?;
        }
        touch(&tx, "genotype")?;
        touch(&tx, "results")?;
        tx.commit().map_err(sql)?;
        store.genotypes = None;
        metadata(store)
    })
}

/// Loads every genotype for Run all. Most rows cannot match, so the catalog pre-filter needs fast lookups.
pub(crate) fn with_genotypes<R>(store: &mut Store, f: impl FnOnce(&HashMap<String, Value>) -> R) -> Result<R, String> {
    if store.genotypes.is_none() {
        let mut rows = store.conn.prepare("SELECT rsid,call FROM genotypes").map_err(sql)?;
        let map = rows.query_map([], |r| Ok((r.get::<_, String>(0)?, Value::String(r.get(1)?)))).map_err(sql)?.collect::<Result<HashMap<_, _>, _>>().map_err(sql)?;
        store.genotypes = Some(map);
    }
    Ok(f(store.genotypes.as_ref().unwrap()))
}
pub(crate) fn release_genotypes(store: &mut Store) {
    if let Some(map) = store.genotypes.take() {
        for (mut rsid, mut call) in map { use zeroize::Zeroize; rsid.zeroize(); if let Value::String(s) = &mut call { s.zeroize(); } }
    }
}

fn number(v: &Value) -> Option<f64> { v.as_f64().or_else(|| v.as_str().and_then(|s| s.parse().ok())) }
/// Upserts saved results, last write wins per study as in the session.
pub(crate) fn upsert(conn: &Connection, rows: &[Value], source: &str) -> Result<(), String> {
    let mut insert = conn.prepare_cached("INSERT INTO results(study_id,source,trait,risk_level,effect_type,effect_rank,p_mlog,risk_score,row) VALUES(?1,?2,?3,?4,?5,?6,?7,?8,?9)
        ON CONFLICT(study_id) DO UPDATE SET source=excluded.source,trait=excluded.trait,risk_level=excluded.risk_level,effect_type=excluded.effect_type,effect_rank=excluded.effect_rank,p_mlog=excluded.p_mlog,risk_score=excluded.risk_score,row=excluded.row").map_err(sql)?;
    for row in rows {
        let id = row["studyId"].as_i64().ok_or("Invalid result")?;
        let score = number(&row["riskScore"]).unwrap_or(1.0);
        // Effect size sorting: beta values are trait changes; odds ratios compare on a log scale.
        let rank = if text(row, "effectType") == "beta" { score.abs() } else { score.max(1e-9).ln().abs() };
        insert.execute(params![id, source, text(row, "traitName"), text(row, "riskLevel"), text(row, "effectType"), rank, number(&row["pValueMlog"]), score, row.to_string()]).map_err(sql)?;
    }
    Ok(())
}
pub(crate) fn result_count(conn: &Connection) -> Result<i64, String> {
    conn.query_row("SELECT count(*) FROM results", [], |r| r.get(0)).map_err(sql)
}
fn rows(conn: &Connection, query: &str, args: impl rusqlite::Params) -> Result<Vec<Value>, String> {
    let mut statement = conn.prepare(query).map_err(sql)?;
    let out = statement.query_map(args, |r| r.get::<_, String>(0)).map_err(sql)?
        .map(|row| row.map_err(sql).and_then(|text| serde_json::from_str(&text).map_err(|_| "Saved data is corrupt".to_string())))
        .collect();
    out
}
fn all_rows(conn: &Connection) -> Result<Vec<Value>, String> { rows(conn, "SELECT row FROM results ORDER BY study_id", []) }

/// A small rotating notification queue. Hosts persist only these IDs and trait names outside the vault.
fn today_id(conn: &Connection, input: &Value) -> Result<Option<i64>, String> {
    let query = format!("SELECT s.id FROM journal s JOIN results ON {SAVED_MATCH} WHERE s.day=?1");
    let saved = conn.query_row(&query, [input["day"].as_i64()], |r| r.get(0)).optional().map_err(sql)?;
    Ok(saved.or_else(|| input["todayId"].as_i64()))
}

fn notification_candidates(conn: &Connection, input: &Value) -> Result<Value, String> {
    let preference = interest_filter(conn)?;
    let candidates = "SELECT study_id, trait FROM (
            SELECT study_id, trait, ROW_NUMBER() OVER (
                PARTITION BY trait COLLATE NOCASE
                ORDER BY COALESCE(p_mlog, 0) DESC, effect_rank DESC, study_id
            ) AS position
            FROM results WHERE trim(trait) <> '' AND lower(trait) NOT LIKE '%level%'
        ) WHERE position = 1";
    // Randomize within each pool, leaving every fifth slot for a different topic.
    let query = if let Some(condition) = preference {
        format!("WITH pool AS (SELECT study_id, trait, ({condition}) AS preferred FROM ({candidates})),
            ranked AS (SELECT *, row_number() OVER (PARTITION BY preferred ORDER BY random()) AS n FROM pool)
            SELECT study_id, trait FROM ranked ORDER BY CASE WHEN preferred THEN n ELSE n*4 END, preferred DESC LIMIT 30")
    } else {
        format!("{candidates} ORDER BY RANDOM() LIMIT 30")
    };
    let mut statement = conn.prepare(&query).map_err(sql)?;
    let rows = statement.query_map([], |r| Ok(json!({
        "studyId": r.get::<_, i64>(0)?,
        "traitName": r.get::<_, String>(1)?
    }))).map_err(sql)?;
    let mut queue = rows.collect::<Result<Vec<_>, _>>().map_err(sql)?;
    // Refreshing on unlock must preserve the match already scheduled for today.
    if let (Some(id), Some(day)) = (today_id(conn, input)?, input["day"].as_u64()) {
        if !queue.is_empty() {
            let index = day as usize % queue.len();
            let current = conn.query_row(
                "SELECT trait FROM results WHERE study_id=?1 AND trim(trait)<>'' AND lower(trait) NOT LIKE '%level%'",
                [id], |r| r.get::<_, String>(0),
            ).optional().map_err(sql)?;
            if let Some(name) = current {
                if let Some(old) = queue.iter().position(|item| text(item, "traitName").eq_ignore_ascii_case(&name)) {
                    queue.swap(index, old);
                }
                queue[index] = json!({"studyId":id, "traitName":name});
            }
        }
    }
    Ok(Value::Array(queue))
}

/// Matches individual studies, looking up only the genotypes they reference.
fn analyze(store: &mut Store, input: &Value) -> Result<Value, String> {
    let studies = array(&input["studies"]);
    let mut genotypes = Map::new();
    {
        let mut lookup = store.conn.prepare_cached("SELECT call FROM genotypes WHERE rsid=?1").map_err(sql)?;
        for study in studies {
            for id in text(study, "snps").split(|c: char| c == ';' || c == ',' || c.is_whitespace()).chain(text(study, "strongest_snp_risk_allele").split('-').take(1)).filter(|s| !s.is_empty()) {
                if let Some(call) = lookup.query_row([id], |r| r.get::<_, String>(0)).optional().map_err(sql)? { genotypes.insert(id.to_string(), json!(call)); }
            }
        }
    }
    let matches = analysis::run(studies, analysis::Genotypes::Json(&genotypes), input["strict"] == true, text(input, "now"), false);
    let tx = store.conn.unchecked_transaction().map_err(sql)?;
    for study in studies {
        let Some(id) = study["id"].as_i64() else { continue };
        let accession = text(study, "study_accession");
        if accession.is_empty() { continue }
        let previous = rows(&tx, "SELECT row FROM results WHERE source='catalog' AND study_id=?1", [id])?;
        if previous.first().is_some_and(|row| text(row, "gwasId") == accession) {
            tx.execute("DELETE FROM results WHERE source='catalog' AND study_id=?1", [id]).map_err(sql)?;
        }
    }
    upsert(&tx, &matches, "catalog")?;
    touch(&tx, "results")?;
    tx.commit().map_err(sql)?;
    Ok(json!(matches))
}

fn daily_discovery(conn: &Connection, input: &Value) -> Result<Value, String> {
    let id = today_id(conn, input)?.unwrap_or(-1);
    let day = input["day"].as_i64().unwrap_or(0);
    let mut discovery = rows(conn, "SELECT row FROM results WHERE study_id=?1", [id])?.pop();
    if discovery.is_none() {
        // With notifications off, rotate locally without saving a queue outside the vault.
        let eligible = "trim(trait)<>'' AND lower(trait) NOT LIKE '%level%'";
        let mut filters = Vec::new();
        if let Some(preferred) = interest_filter(conn)? {
            let extra = if day.rem_euclid(5)==4 { "NOT" } else { "" };
            filters.push(format!("{eligible} AND {extra} ({preferred})"));
        }
        filters.push(eligible.to_string());
        for filter in filters {
            let count: i64 = conn.query_row(&format!("SELECT count(*) FROM results WHERE {filter}"), [], |r| r.get(0)).map_err(sql)?;
            if count > 0 {
                discovery = rows(conn, &format!("SELECT row FROM results WHERE {filter} ORDER BY study_id LIMIT 1 OFFSET ?1"), [day.rem_euclid(count)])?.pop();
                break;
            }
        }
        if discovery.is_none() { return Ok(Value::Null); }
    }
    let row = discovery.unwrap_or(Value::Null);
    let name = text(&row, "traitName");
    conn.execute("INSERT INTO journal(day,id,trait_name,accession) VALUES(?1,?2,?3,?4)
        ON CONFLICT(day) DO UPDATE SET id=?2,trait_name=?3,accession=?4
        WHERE id<>?2 OR trait_name<>?3 OR accession<>?4",
        params![day, row["studyId"].as_i64(), name, text(&row, "gwasId")]).map_err(sql)?;
    let timing = ["chronotype","morningness","eveningness","sleep timing","morning person"].iter().any(|k| name.to_lowercase().contains(k));
    let (title,blurb) = if timing {
        ("Are you a night owl?", "Explore the link between your DNA and sleep timing.")
    } else {
        (name, "See how your DNA matches this study.")
    };
    Ok(json!({"studyId":row["studyId"], "title":title, "blurb":blurb}))
}

fn topic_terms(topic: &str) -> &'static [&'static str] {
    match topic {
        "Women" => &["menopause","menarche","menstrual","ovarian","endometriosis","polycystic ovary","pcos","pregnancy","uterine","breast cancer","premenstrual"],
        "Fitness" => &["fitness","physical activity","exercise","grip strength","muscle strength","walking pace","endurance","aerobic","vo2"],
        "Skin" => &["skin","acne","eczema","freckle","sunburn","tanning","wrinkle","rosacea"],
        "Mood" => &["mood","happiness","well-being","wellbeing","depression","depressive","anxiety","positive affect","stress response"],
        "Aging" => &["longevity","lifespan","healthspan","ageing","aging","frailty","telomere length","parental age at death"],
        "Nutrition" => &["nutrition","food","diet","coffee","caffeine","vitamin","lactose","eating","intake","taste","appetite"],
        "Sleep" => &["sleep","insomnia","chronotype","morningness","eveningness","morning person","snoring","circadian","nap duration"],
        "Mind" => &["cognit","memory","intelligence","reaction time","depression","anxiety","neuroticism","brain","adhd","attention"],
        "Appearance" => &["hair","skin","eye color","eye colour","freckle","baldness","pigment","facial","tanning"],
        _ => &[],
    }
}

// Only static terms from topic_terms enter SQL, never preference strings.
fn topic_filter(terms: impl Iterator<Item=&'static str>) -> Option<String> {
    let clauses = terms.map(|term| match term {
        "aging" => "' ' || lower(trait) GLOB '*[^a-z]aging*'".to_owned(),
        _ => format!("instr(lower(trait),'{term}')>0"),
    }).collect::<Vec<_>>();
    (!clauses.is_empty()).then(|| clauses.join(" OR "))
}

fn interests(conn: &Connection, input: &Value) -> Result<Value,String> {
    if let Some(topics) = input["topics"].as_array() {
        let mut names = std::collections::BTreeSet::new();
        for value in topics {
            let name = value.as_str().ok_or("Invalid interest")?;
            if topic_terms(name).is_empty() { return Err("Unknown interest".into()); }
            names.insert(name);
        }
        set_meta(conn, "discovery_interests", &json!(names).to_string())?;
    }
    let raw = meta(conn, "discovery_interests")?.unwrap_or_else(|| "[]".into());
    serde_json::from_str(&raw).map_err(|_| "Invalid interests".into())
}

pub(crate) fn interest_filter(conn:&Connection) -> Result<Option<String>,String> {
    let topics = interests(conn,&Value::Null)?;
    Ok(topic_filter(array(&topics).iter().flat_map(|v| topic_terms(v.as_str().unwrap_or("")).iter().copied())))
}

fn trait_note(conn:&Connection, input:&Value) -> Result<Value,String> {
    let id = input["studyId"].as_i64().ok_or("Missing study ID")?;
    if let Some(body) = input["body"].as_str() {
        let body = body.trim();
        if body.is_empty() {
            conn.execute("DELETE FROM trait_notes WHERE id=?1",[id]).map_err(sql)?;
        } else {
            let count = conn.execute("INSERT OR REPLACE INTO trait_notes(id,trait_name,accession,body)
                SELECT study_id,trait,coalesce(json_extract(row,'$.gwasId'),''),?2 FROM results WHERE study_id=?1",
                params![id,body]).map_err(sql)?;
            if count==0 { return Err("This match is no longer available.".into()); }
        }
    }
    let query = format!("SELECT body FROM trait_notes s JOIN results ON {SAVED_MATCH} WHERE s.id=?1");
    let note:Option<String> = conn.query_row(&query,[id],|r| r.get(0)).optional().map_err(sql)?;
    Ok(json!(note.unwrap_or_default()))
}

const SAVED_MATCH: &str = "s.id=study_id AND s.trait_name=trait AND s.accession=coalesce(json_extract(row,'$.gwasId'),'')";

fn favorite(conn: &Connection, input: &Value) -> Result<Value, String> {
    let id = input["studyId"].as_i64().ok_or("Missing study ID")?;
    if let Some(save) = input["save"].as_bool() {
        if save {
            let count = conn.execute("INSERT OR REPLACE INTO favorites(id,trait_name,accession)
                SELECT study_id,trait,coalesce(json_extract(row,'$.gwasId'),'') FROM results WHERE study_id=?1", [id]).map_err(sql)?;
            if count == 0 { return Err("This match is no longer available.".into()); }
        } else {
            conn.execute("DELETE FROM favorites WHERE id=?1", [id]).map_err(sql)?;
        }
        return Ok(json!(save));
    }
    let query = format!("SELECT EXISTS(SELECT 1 FROM favorites s JOIN results ON {SAVED_MATCH} WHERE s.id=?1)");
    conn.query_row(&query, [id], |r| r.get::<_, bool>(0)).map(|v| json!(v)).map_err(sql)
}

/// Keep at most three IDs per pool in memory. Ranking distinct names keeps a common trait
/// with many variants from crowding out the rest of the week's discoveries.
fn weekly_digest(conn: &Connection, week: i64) -> Result<Value, String> {
    use std::hash::{Hash, Hasher};
    let preferred = interest_filter(conn)?.unwrap_or_else(|| "0".into());
    let mut query = conn.prepare(&format!("SELECT min(study_id), ({preferred}) FROM results
        WHERE trim(trait)<>'' AND lower(trait) NOT LIKE '%level%'
        GROUP BY trait COLLATE NOCASE")).map_err(sql)?;
    let mut pools = [std::collections::BinaryHeap::new(),std::collections::BinaryHeap::new()];
    for item in query.query_map([], |row| Ok((row.get::<_,i64>(0)?,row.get::<_,bool>(1)?))).map_err(sql)? {
        let (id,preferred) = item.map_err(sql)?;
        let mut hash = std::collections::hash_map::DefaultHasher::new();
        (week, id).hash(&mut hash);
        let pool = &mut pools[preferred as usize];
        pool.push((hash.finish(), id));
        if pool.len() > 3 { pool.pop(); }
    }
    let [other,matched] = pools;
    let mut picks = matched.into_sorted_vec();
    if !other.is_empty() { picks.truncate(2); }
    picks.extend(other.into_sorted_vec());
    let mut entries = Vec::new();
    for (_, id) in picks.into_iter().take(3) {
        entries.extend(rows(conn, "SELECT row FROM results WHERE study_id=?1", [id])?);
    }
    Ok(json!({"total":entries.len(),"rows":entries,"count":result_count(conn)?}))
}

fn page(store: &Store, input: &Value) -> Result<Value, String> {
    if text(input, "topic") == "Weekly digest" {
        return weekly_digest(&store.conn, input["week"].as_i64().ok_or("Missing week")?);
    }
    let filter = text(input, "filter").to_lowercase();
    let direction = text(input, "direction").to_lowercase();
    let order = match text(input, "sort") { "effect" => "effect_rank DESC, study_id", "pvalue" => "COALESCE(p_mlog,0) DESC, study_id", _ => "study_id" };
    let limit = input["limit"].as_i64().unwrap_or(100).clamp(1, 500);
    let offset = input["offset"].as_i64().unwrap_or(0).max(0);
    let mut condition = String::from("(?1='' OR instr(lower(trait),?1)>0) AND (?2='' OR ?2='all' OR risk_level=?2)");
    if let Some(clause) = topic_filter(topic_terms(text(input, "topic")).iter().copied()) {
        condition.push_str(&format!(" AND ({clause})"));
    }
    let (source, fields, order) = match text(input, "topic") {
        "Notes" => (format!("trait_notes s JOIN results ON {SAVED_MATCH}"), "row", order),
        "Favorites" => (format!("favorites s JOIN results ON {SAVED_MATCH}"), "row", order),
        "Journal" => (format!("journal s JOIN results ON {SAVED_MATCH}"), "json_set(row,'$.journalDay',s.day)", "s.day DESC"),
        _ => ("results".to_string(), "row", order),
    };
    let total: i64 = store.conn.query_row(&format!("SELECT count(*) FROM {source} WHERE {condition}"), params![filter, direction], |r| r.get(0)).map_err(sql)?;
    let page = rows(&store.conn, &format!("SELECT {fields} FROM {source} WHERE {condition} ORDER BY {order} LIMIT ?3 OFFSET ?4"), params![filter, direction, limit, offset])?;
    let mut result = json!({"total":total,"count":result_count(&store.conn)?,"rows":page});
    // Keep private text out of the result objects used by reports and AI.
    if input["topic"] == "Notes" && input["includeNotePreviews"] == true {
        let query = format!("SELECT s.id, s.body FROM {source} WHERE {condition} ORDER BY {order} LIMIT ?3 OFFSET ?4");
        let mut statement = store.conn.prepare(&query).map_err(sql)?;
        let mut notes = json!({});
        let mut cursor = statement.query(params![filter, direction, limit, offset]).map_err(sql)?;
        while let Some(row) = cursor.next().map_err(sql)? {
            notes[row.get::<_, i64>(0).map_err(sql)?.to_string()] = json!(row.get::<_, String>(1).map_err(sql)?);
        }
        result["notePreviews"] = notes;
    }
    Ok(result)
}

/// Overview report groups, streamed in the same order and grouping as `reports::partition`.
fn report_groups(store: &Store, n: usize) -> Result<Value, String> {
    if n == 0 || n > 10000 { return Err("Group count must be between 1 and 10000".into()); }
    let mut groups: Vec<(usize, Vec<String>)> = vec![(0, Vec::new()); n];
    let mut statement = store.conn.prepare("SELECT row FROM results ORDER BY abs(risk_score-1.0) DESC, study_id").map_err(sql)?;
    let mut cursor = statement.query([]).map_err(sql)?;
    let mut index = 0;
    while let Some(row) = cursor.next().map_err(sql)? {
        let value: Value = serde_json::from_str(&row.get::<_, String>(0).map_err(sql)?).map_err(|_| "Saved data is corrupt")?;
        let group = &mut groups[index % n];
        group.0 += 1;
        group.1.push(crate::reports::format_results(std::slice::from_ref(&value)));
        index += 1;
    }
    Ok(json!(groups.into_iter().map(|(count, lines)| json!({"count":count,"text":lines.join("\n")})).collect::<Vec<_>>()))
}

pub(crate) fn customization(conn: &Connection) -> Result<Value, String> {
    let mut statement = conn.prepare("SELECT field,value FROM customization").map_err(sql)?;
    let mut fields = Map::new();
    let mut context = String::new();
    for row in statement.query_map([], |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?))).map_err(sql)? {
        let (field, value) = row.map_err(sql)?;
        if field == CONTEXT { context = value } else { fields.insert(field, json!(value)); }
    }
    Ok(json!({"fields":fields,"context":context}))
}
/// Saves customization, stamping only the fields that changed so sync can merge per field.
fn set_customization(store: &Store, value: &Value) -> Result<Value, String> {
    crate::session::validate_customization(value)?;
    let device = meta(&store.conn, "device")?.unwrap_or_default();
    let now = now_ms();
    let mut changed = false;
    let mut entries: Vec<(String, String)> = value["fields"].as_object().into_iter().flatten().map(|(k, v)| (k.clone(), v.as_str().unwrap_or("").to_string())).collect();
    entries.push((CONTEXT.into(), text(value, "context").into()));
    for (field, text) in entries {
        let current: Option<String> = store.conn.query_row("SELECT value FROM customization WHERE field=?1", [&field], |r| r.get(0)).optional().map_err(sql)?;
        if current.as_deref() == Some(text.as_str()) || (current.is_none() && text.is_empty()) { continue; }
        store.conn.execute("INSERT INTO customization(field,value,updated_at,device) VALUES(?1,?2,?3,?4) ON CONFLICT(field) DO UPDATE SET value=excluded.value,updated_at=excluded.updated_at,device=excluded.device", params![field, text, now, device]).map_err(sql)?;
        changed = true;
    }
    if changed { touch(&store.conn, "customization")?; }
    Ok(json!(changed))
}

fn import_results(store: &Store, input: &Value) -> Result<Value, String> {
    let imported = results::import(input)?;
    let rows = array(&imported["results"]);
    results::validate_snapshot(&json!({"version":1,"results":rows}))?;
    let tx = store.conn.unchecked_transaction().map_err(sql)?;
    // As before, importing a results file replaces the saved results.
    tx.execute_batch("DELETE FROM results; DELETE FROM favorites; DELETE FROM journal; DELETE FROM trait_notes; DELETE FROM meta WHERE key='dna_story';").map_err(sql)?;
    upsert(&tx, rows, "imported")?;
    touch(&tx, "imported-results")?;
    touch(&tx, "results")?;
    tx.commit().map_err(sql)?;
    Ok(json!(rows.len()))
}

/// Unused report passes per report type.
pub(crate) fn passes(conn: &Connection) -> Result<Value, String> {
    let mut statement = conn.prepare("SELECT report_type, count(*) - (SELECT count(*) FROM report_pass_uses u WHERE u.report_type=p.report_type) FROM report_passes p GROUP BY report_type").map_err(sql)?;
    let mut out = Map::new();
    for row in statement.query_map([], |r| Ok((r.get::<_, String>(0)?, r.get::<_, i64>(1)?))).map_err(sql)? { let (t, n) = row.map_err(sql)?; if n > 0 { out.insert(t, json!(n)); } }
    Ok(Value::Object(out))
}
/// Credits a store transaction once. Returns whether it was new.
fn credit_pass(conn: &Connection, input: &Value) -> Result<Value, String> {
    let (id, kind) = (text(input, "transactionId"), text(input, "reportType"));
    if id.is_empty() || !["overview", "healthspan", "top_traits"].contains(&kind) { return Err("Invalid report pass".into()); }
    let added = conn.execute("INSERT OR IGNORE INTO report_passes(transaction_id,report_type) VALUES(?1,?2)", [id, kind]).map_err(sql)? > 0;
    if added { touch(conn, "report-passes")?; }
    Ok(json!(added))
}
/// Records one use of a pass for a report type. Returns whether one was available.
fn use_pass(conn: &Connection, input: &Value) -> Result<Value, String> {
    let kind = text(input, "reportType");
    if passes(conn)?[kind].as_i64().unwrap_or(0) <= 0 { return Ok(json!(false)); }
    conn.execute("INSERT INTO report_pass_uses(use_id,report_type) VALUES(?1,?2)", [hex(&random::<16>()?).as_str(), kind]).map_err(sql)?;
    touch(conn, "report-passes")?;
    Ok(json!(true))
}

fn finalize_report(conn: &Connection, input: &Value) -> Result<Value, String> {
    let tx = conn.unchecked_transaction().map_err(sql)?;
    if !use_pass(&tx, input)?.as_bool().unwrap_or(false) {
        return Err("No report pass is available".into());
    }
    set_meta(&tx, "last_work", text(input, "value"))?;
    tx.commit().map_err(sql)?;
    Ok(json!(true))
}

/// The user's results for a chat question or research angle: those from the studies `accessions` lists, in that order
/// (most similar first), as on the web. Without any matches, it falls back to the scores furthest
/// from neutral, like getTopResultsByEffect in lib/results-database.ts.
fn relevant_results(conn: &Connection, input: &Value, limit: usize) -> Result<Vec<Value>, String> {
    let limit = limit as i64;
    let tx = conn.unchecked_transaction().map_err(sql)?;
    tx.execute_batch("CREATE TEMP TABLE IF NOT EXISTS angle_studies(accession TEXT PRIMARY KEY, rank INTEGER NOT NULL); DELETE FROM angle_studies;").map_err(sql)?;
    {
        let mut insert = tx.prepare("INSERT OR IGNORE INTO angle_studies(accession,rank) VALUES(?1,?2)").map_err(sql)?;
        for (rank, accession) in array(&input["accessions"]).iter().filter_map(Value::as_str).enumerate() { insert.execute(params![accession, rank as i64]).map_err(sql)?; }
    }
    let mut found = rows(&tx, "SELECT r.row FROM results r JOIN angle_studies a ON a.accession=json_extract(r.row,'$.gwasId') ORDER BY a.rank, r.study_id LIMIT ?1", [limit])?;
    if found.is_empty() { found = rows(&tx, "SELECT row FROM results ORDER BY abs(risk_score-1.0) DESC, study_id LIMIT ?1", [limit])?; }
    tx.commit().map_err(sql)?;
    Ok(found)
}

pub fn dispatch(op: &str, input: &Value) -> Result<Value, String> {
    let handle = input["store"].as_u64().ok_or("Invalid store")?;
    with(handle, |store| match op {
        "store_metadata" => metadata(store),
        "store_analyze" => analyze(store, input),
        "store_results_page" => page(store, input),
        "store_result" => rows(&store.conn, "SELECT row FROM results WHERE study_id=?1", [input["studyId"].as_i64().unwrap_or(-1)]).map(|mut r| r.pop().unwrap_or(Value::Null)),
        "store_notification_candidates" => notification_candidates(&store.conn, input),
        "store_trait_note" => trait_note(&store.conn,input),
        "store_interests" => interests(&store.conn,input),
        "store_favorite" => favorite(&store.conn, input),
        "store_story" => crate::story::plan(&store.conn),
        "store_story_save" => crate::story::save(&store.conn,input),
        "store_daily_discovery" => daily_discovery(&store.conn, input),
        "store_result_count" => result_count(&store.conn).map(|n| json!(n)),
        // The Home dashboard: category counts plus the highlight insight over every saved result.
        "store_preview" => {
            let rows = all_rows(&store.conn)?;
            Ok(json!({"categories":crate::preview::category_counts(&rows),"insight":crate::preview::insight(&Value::Array(rows))}))
        }
        // AI commentary on one matched result, with the user's most related results as context.
        "store_commentary_prompt" => {
            let id = input["studyId"].as_i64().unwrap_or(-1);
            let current = rows(&store.conn, "SELECT row FROM results WHERE study_id=?1", [id])?.pop().ok_or("Match this study with your DNA first.")?;
            let related = relevant_results(&store.conn, input, 499)?;
            let mut prompt = input.clone();
            prompt["result"] = current;
            prompt["results"] = json!(related);
            Ok(crate::research::commentary_prompt(&prompt))
        }
        // Reports read every result once while building the prompt; nothing stays loaded afterwards.
        "store_report_prompt" => Ok(crate::reports::prompt(&json!({"kind":input["kind"],"customization":input["customization"],"context":input["context"],"results":all_rows(&store.conn)?}))),
        "store_report_groups" => report_groups(store, input["groups"].as_u64().unwrap_or(1) as usize),
        "store_export" => Ok(json!(results::export(&all_rows(&store.conn)?))),
        "store_import_results" => import_results(store, input),
        "store_customization" => customization(&store.conn),
        "store_passes" => passes(&store.conn),
        // The first question includes the user's results most relevant to it; follow-ups don't.
        "store_chat_prompt" => {
            let mut prompt = input.clone();
            // The studies that fed the first answer are returned too, so the apps can show them like the web's "studies used" list.
            let mut used = json!([]);
            if crate::array(&input["history"]).is_empty() { used = json!(relevant_results(&store.conn, input, crate::research::CHAT_RESULTS)?); prompt["results"] = used.clone(); }
            prompt["totalResults"] = json!(result_count(&store.conn)?);
            let mut out = crate::research::chat_prompt(&prompt);
            out["usedResults"] = used;
            Ok(out)
        }
        "store_research_angle_prompt" => {
            let results = relevant_results(&store.conn, input, crate::research::RESULTS_PER_ANGLE)?;
            let count = results.len();
            let mut prompt = input.clone(); prompt["results"] = json!(results);
            let mut out = crate::research::angle_prompt(&prompt); out["resultsCount"] = json!(count);
            Ok(out)
        }
        "store_pass_credit" => credit_pass(&store.conn, input),
        "store_pass_use" => use_pass(&store.conn, input),
        "store_pass_finalize_report" => finalize_report(&store.conn, input),
        "store_set_customization" => set_customization(store, &input["customization"]),
        // Generic encrypted values (last report, chat transcript). Same meta table as device/settings.
        "store_get_value" => Ok(json!(meta(&store.conn, text(input, "key"))?)),
        "store_set_value" => { set_meta(&store.conn, text(input, "key"), text(input, "value"))?; Ok(json!(true)) }
        _ => Err("Unknown store operation".into()),
    })
}

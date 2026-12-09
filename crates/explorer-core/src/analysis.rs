//! Deterministic batch analysis. Native clients use a bounded CPU pool; WASM workers
//! execute the identical scorer without requiring shared memory or cross-origin isolation.
use crate::{results,risk,text};
use serde_json::{json,Value};
use std::collections::HashMap;
#[derive(Clone,Copy)]
pub enum Genotypes<'a> { Session(&'a HashMap<String,Value>), Json(&'a serde_json::Map<String,Value>) }
impl<'a> Genotypes<'a> {
    fn get(self,id:&str)->Option<&'a Value>{match self{Self::Session(values)=>values.get(id),Self::Json(values)=>values.get(id)}}
}
/// Strict Run all matching needs a called genotype for the risk allele's SNP that contains the
/// risk base. Returns that SNP and genotype. The catalog reader also uses this to skip rows
/// before building them, so both paths share one rule.
pub(crate) fn strict_candidate<'a,'b>(allele:&'b str,genotypes:Genotypes<'a>)->Option<(&'b str,&'a str)> {
    let mut parts=allele.split('-');let id=parts.next()?;let base=parts.next().filter(|s|!s.is_empty())?;
    let gt=genotypes.get(id)?.as_str()?;
    (gt.len()==2 && gt.bytes().all(|c|b"ACGT".contains(&c)) && gt.contains(base)).then_some((id,gt))
}
fn study(study:&Value,genotypes:Genotypes<'_>,strict:bool,now:&str)->Option<Value> {
    let snps=text(study,"snps");let allele=text(study,"strongest_snp_risk_allele");let size=text(study,"or_or_beta");
    // Most catalog rows do not match this person's DNA. Reject them before parsing
    // effect sizes, constructing JSON or allocating a list of variant IDs.
    if snps.is_empty() || allele.is_empty() {return None}
    let mut matches=serde_json::Map::new();
    if strict {
        if size.is_empty(){return None}
        let (id,gt)=strict_candidate(allele,genotypes)?;
        if !snps.split(|c:char|c==';'||c==','||c.is_whitespace()).any(|s|s==id){return None}
        matches.insert(id.to_string(),json!(gt));
    } else {
        for id in snps.split(|c:char|c==';'||c==','||c.is_whitespace()).filter(|s|!s.is_empty()) {
            if let Some(gt)=genotypes.get(id){matches.insert(id.to_string(),gt.clone());}
        }
        if matches.is_empty(){return None}
    }
    let effect=risk::effect(size,text(study,"ci_text"));
    let analysis=risk::analyze(&json!({"genotypes":matches,"snps":snps,"riskAllele":allele,"effectSize":effect["effectSize"],"effectType":effect["effectType"],"confidenceInterval":study["ci_text"],"gwasId":study["study_accession"]}));
    (analysis["hasMatch"]==true).then(|| {
        let mut row = results::saved(study, &analysis, now);
        if row["riskScore"].as_f64() == Some(0.0) && risk::float(text(&effect, "effectSize")) == Some(0.0) {
            row["riskScore"] = json!(1.0);
            row["riskLevel"] = json!("neutral");
        }
        row
    })
}
pub fn run(studies:&[Value],genotypes:Genotypes<'_>,strict:bool,now:&str,parallel:bool)->Vec<Value> {
    #[cfg(not(target_arch="wasm32"))]
    if parallel && studies.len()>=512 {
        use rayon::prelude::*;
        static POOL:std::sync::OnceLock<Option<rayon::ThreadPool>>=std::sync::OnceLock::new();
        let pool=POOL.get_or_init(||rayon::ThreadPoolBuilder::new().num_threads(std::thread::available_parallelism().map(usize::from).unwrap_or(1).min(4)).thread_name(|i|format!("explorer-analysis-{i}")).build().ok());
        if let Some(pool)=pool {
            // Indexed collection preserves catalog order even if threads finish out of order.
            return pool.install(||studies.par_iter().map(|row|study(row,genotypes,strict,now)).collect::<Vec<_>>()).into_iter().flatten().collect();
        }
    }
    #[cfg(target_arch="wasm32")]
    let _=parallel;
    studies.iter().filter_map(|row|study(row,genotypes,strict,now)).collect()
}

use crate::ml_engine::{
    dot_product, embed_text, extract_entities, tokenize, CategoryPrediction, ExtractedEntities,
    UserMlModel,
};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap};
use std::fs;
use std::path::{Path, PathBuf};
use std::time::Instant;

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum SortOrder {
    Relevance = 0,
    DateDesc = 1,
    DateAsc = 2,
    TitleAsc = 3,
    CategoryAsc = 4,
    PagesDesc = 5,
}

impl SortOrder {
    pub fn from_i32(v: i32) -> Self {
        match v {
            1 => Self::DateDesc,
            2 => Self::DateAsc,
            3 => Self::TitleAsc,
            4 => Self::CategoryAsc,
            5 => Self::PagesDesc,
            _ => Self::Relevance,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DocumentInput {
    pub id: String,
    pub title: String,
    pub category: Option<String>,
    pub tags: Vec<String>,
    pub ocr_text: String,
    pub created_at_ms: i64,
    pub page_count: u32,
    pub size_bytes: u64,
    pub thumbnail_path: String,
    pub page_paths: Vec<String>,
    #[serde(default)]
    pub embedding: Vec<f32>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DocumentRecord {
    pub id: String,
    pub title: String,
    pub category: String,
    pub category_confidence: f32,
    pub tags: Vec<String>,
    pub ocr_text: String,
    pub summary: String,
    pub entities: ExtractedEntities,
    pub created_at_ms: i64,
    pub updated_at_ms: i64,
    pub page_count: u32,
    pub size_bytes: u64,
    pub thumbnail_path: String,
    pub page_paths: Vec<String>,
    pub embedding: Vec<f32>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SearchHit {
    pub doc: DocumentRecord,
    pub score: f32,
    pub match_snippet: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SearchResponse {
    pub hits: Vec<SearchHit>,
    pub total_indexed: usize,
    pub latency_us: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EngineStats {
    pub total_docs: usize,
    pub total_terms: usize,
    pub total_trained_docs: u32,
    pub user_feedback_count: u32,
    pub categories: Vec<(String, usize)>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct Posting {
    doc_idx: usize,
    weighted_tf: f32,
}

#[derive(Debug, Serialize, Deserialize)]
struct PersistedState {
    docs: Vec<DocumentRecord>,
    ml_model: UserMlModel,
}

pub struct ScanEngine {
    docs: Vec<DocumentRecord>,
    id_to_idx: HashMap<String, usize>,
    inverted: BTreeMap<String, Vec<Posting>>,
    doc_lengths: Vec<f32>,
    avg_doc_len: f32,
    ml_model: UserMlModel,
    storage_path: Option<PathBuf>,
}

impl Default for ScanEngine {
    fn default() -> Self {
        Self::new(None)
    }
}

impl ScanEngine {
    pub fn new(data_dir: Option<&Path>) -> Self {
        let storage_path = data_dir.map(|d| d.join("scanforge_db.json"));
        let mut engine = Self {
            docs: Vec::new(),
            id_to_idx: HashMap::new(),
            inverted: BTreeMap::new(),
            doc_lengths: Vec::new(),
            avg_doc_len: 1.0,
            ml_model: UserMlModel::default(),
            storage_path,
        };
        engine.load_from_disk();
        engine
    }

    pub fn load_from_disk(&mut self) {
        let Some(ref path) = self.storage_path else {
            return;
        };
        if let Ok(bytes) = fs::read(path) {
            if let Ok(state) = serde_json::from_slice::<PersistedState>(&bytes) {
                self.docs = state.docs;
                self.ml_model = state.ml_model;
                self.rebuild_index();
            }
        }
    }

    pub fn save_to_disk(&self) {
        let Some(ref path) = self.storage_path else {
            return;
        };
        if let Some(parent) = path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        let state = PersistedState {
            docs: self.docs.clone(),
            ml_model: self.ml_model.clone(),
        };
        if let Ok(json) = serde_json::to_vec(&state) {
            let tmp = path.with_extension("json.tmp");
            if fs::write(&tmp, &json).is_ok() {
                let _ = fs::rename(&tmp, path);
            }
        }
    }

    /// Upserts a document, runs local ML classification + entity extraction + embedding,
    /// trains the local ML model on the document data, and updates the sorted/inverted index.
    pub fn upsert_document(&mut self, input: DocumentInput) -> DocumentRecord {
        let mut combined_text = String::with_capacity(input.title.len() + input.ocr_text.len() + 64);
        combined_text.push_str(&input.title);
        combined_text.push(' ');
        combined_text.push_str(&input.ocr_text);

        let pred: CategoryPrediction = self.ml_model.predict_category(&combined_text);
        let chosen_category = match input.category {
            Some(ref c) if !c.trim().is_empty() => c.trim().to_string(),
            _ => pred.category.clone(),
        };
        let is_user_override = input
            .category
            .as_ref()
            .map(|c| !c.trim().is_empty())
            .unwrap_or(false);

        let mut tags = input.tags;
        if tags.is_empty() {
            tags = pred.suggested_tags.clone();
        }

        // Feed the user's document data into the local ML model!
        self.ml_model
            .train_on_document(&combined_text, &chosen_category, &tags, is_user_override);

        let entities = extract_entities(&combined_text);
        let embedding = if !input.embedding.is_empty() {
            input.embedding
        } else {
            embed_text(&combined_text)
        };
        let summary = build_summary(&input.ocr_text, &entities);

        let record = DocumentRecord {
            id: input.id.clone(),
            title: if input.title.trim().is_empty() {
                format!("Scan {}", &input.id.chars().take(6).collect::<String>())
            } else {
                input.title
            },
            category: chosen_category,
            category_confidence: if is_user_override { 1.0 } else { pred.confidence },
            tags,
            ocr_text: input.ocr_text,
            summary,
            entities,
            created_at_ms: input.created_at_ms,
            updated_at_ms: input.created_at_ms,
            page_count: input.page_count.max(1),
            size_bytes: input.size_bytes,
            thumbnail_path: input.thumbnail_path,
            page_paths: input.page_paths,
            embedding,
        };

        if let Some(&idx) = self.id_to_idx.get(&record.id) {
            self.docs[idx] = record.clone();
        } else {
            let idx = self.docs.len();
            self.id_to_idx.insert(record.id.clone(), idx);
            self.docs.push(record.clone());
        }

        self.rebuild_index();
        self.save_to_disk();
        record
    }

    /// Explicit user feedback loop: updates a document's category/tags/title and
    /// reinforces the local ML model with higher weight.
    pub fn train_feedback(
        &mut self,
        doc_id: &str,
        new_category: &str,
        new_tags: Vec<String>,
        new_title: Option<String>,
    ) -> Option<DocumentRecord> {
        let &idx = self.id_to_idx.get(doc_id)?;
        {
            let doc = &mut self.docs[idx];
            if let Some(t) = new_title {
                if !t.trim().is_empty() {
                    doc.title = t.trim().to_string();
                }
            }
            doc.category = new_category.trim().to_string();
            doc.category_confidence = 1.0;
            doc.tags = new_tags.clone();

            let combined = format!("{} {}", doc.title, doc.ocr_text);
            self.ml_model
                .train_on_document(&combined, &doc.category, &new_tags, true);
        }
        self.rebuild_index();
        self.save_to_disk();
        Some(self.docs[idx].clone())
    }

    pub fn delete_document(&mut self, doc_id: &str) -> bool {
        if let Some(&idx) = self.id_to_idx.get(doc_id) {
            self.docs.remove(idx);
            self.rebuild_index();
            self.save_to_disk();
            true
        } else {
            false
        }
    }

    /// Rebuilds the BTreeMap inverted index & id map in O(total_tokens * log V).
    fn rebuild_index(&mut self) {
        self.id_to_idx.clear();
        self.inverted.clear();
        self.doc_lengths.clear();

        let mut total_len = 0.0f32;
        for (idx, doc) in self.docs.iter().enumerate() {
            self.id_to_idx.insert(doc.id.clone(), idx);

            let mut term_weights: HashMap<String, f32> = HashMap::new();
            for tok in tokenize(&doc.title) {
                *term_weights.entry(tok).or_insert(0.0) += 3.0;
            }
            for tag in &doc.tags {
                for tok in tokenize(tag) {
                    *term_weights.entry(tok).or_insert(0.0) += 2.5;
                }
            }
            for tok in tokenize(&doc.category) {
                *term_weights.entry(tok).or_insert(0.0) += 2.0;
            }
            for tok in tokenize(&doc.ocr_text) {
                *term_weights.entry(tok).or_insert(0.0) += 1.0;
            }

            let doc_len: f32 = term_weights.values().sum();
            total_len += doc_len;
            self.doc_lengths.push(doc_len.max(1.0));

            for (term, w) in term_weights {
                self.inverted.entry(term).or_default().push(Posting {
                    doc_idx: idx,
                    weighted_tf: w,
                });
            }
        }

        self.avg_doc_len = if self.docs.is_empty() {
            1.0
        } else {
            (total_len / self.docs.len() as f32).max(1.0)
        };
    }

    /// Hybrid BM25 + Prefix/Fuzzy + Dense Semantic Vector search with RRF fusion and sorting.
    pub fn search(
        &self,
        query: &str,
        category_filter: Option<&str>,
        sort_order: SortOrder,
        limit: usize,
    ) -> SearchResponse {
        let start = Instant::now();
        let trimmed = query.trim();
        let cat_filter = category_filter
            .map(|c| c.trim())
            .filter(|c| !c.is_empty() && *c != "All");

        let mut hits: Vec<SearchHit> = if trimmed.is_empty() {
            self.docs
                .iter()
                .filter(|d| cat_filter.map(|c| d.category == c).unwrap_or(true))
                .map(|d| SearchHit {
                    doc: d.clone(),
                    score: 1.0,
                    match_snippet: d.summary.clone(),
                })
                .collect()
        } else {
            let q_tokens = tokenize(trimmed);
            let q_emb = embed_text(trimmed);
            let n_docs = self.docs.len().max(1) as f32;
            let k1 = 1.5f32;
            let b = 0.75f32;

            let mut bm25_scores = vec![0.0f32; self.docs.len()];

            for qt in &q_tokens {
                // Exact + BTreeMap range prefix lookup
                let mut matched_terms: Vec<(&str, f32)> = Vec::new();
                if self.inverted.contains_key(qt) {
                    matched_terms.push((qt.as_str(), 1.0));
                }
                if qt.len() >= 2 {
                    let prefix = qt.as_str();
                    for (term, _) in self.inverted.range(qt.clone()..) {
                        if !term.starts_with(prefix) {
                            break;
                        }
                        if term != qt {
                            matched_terms.push((term.as_str(), 0.65));
                        }
                        if matched_terms.len() >= 12 {
                            break;
                        }
                    }
                }
                // Fuzzy typo fallback (edit distance <= 1 for terms >= 4 chars)
                if matched_terms.is_empty() && qt.len() >= 4 {
                    for term in self.inverted.keys() {
                        if (term.len() as isize - qt.len() as isize).abs() <= 1
                            && edit_distance_le_1(qt, term)
                        {
                            matched_terms.push((term.as_str(), 0.5));
                            if matched_terms.len() >= 6 {
                                break;
                            }
                        }
                    }
                }

                for (term, boost) in matched_terms {
                    if let Some(postings) = self.inverted.get(term) {
                        let df = postings.len() as f32;
                        let idf = ((n_docs - df + 0.5) / (df + 0.5) + 1.0).ln().max(0.1);
                        for p in postings {
                            let dl = self.doc_lengths[p.doc_idx];
                            let tf = p.weighted_tf;
                            let num = tf * (k1 + 1.0);
                            let den = tf + k1 * (1.0 - b + b * (dl / self.avg_doc_len));
                            bm25_scores[p.doc_idx] += idf * (num / den) * boost;
                        }
                    }
                }
            }

            // Rank by BM25 and by Dense Semantic Vector for RRF fusion
            let mut bm25_rank_order: Vec<usize> = (0..self.docs.len())
                .filter(|&i| bm25_scores[i] > 0.0)
                .collect();
            bm25_rank_order.sort_by(|&a, &b| {
                bm25_scores[b]
                    .partial_cmp(&bm25_scores[a])
                    .unwrap_or(std::cmp::Ordering::Equal)
            });

            let mut vec_scores: Vec<f32> = self
                .docs
                .iter()
                .map(|d| dot_product(&q_emb, &d.embedding).max(0.0))
                .collect();
            for s in &mut vec_scores {
                if *s < 0.08 {
                    *s = 0.0;
                }
            }
            let mut vec_rank_order: Vec<usize> = (0..self.docs.len())
                .filter(|&i| vec_scores[i] > 0.0)
                .collect();
            vec_rank_order.sort_by(|&a, &b| {
                vec_scores[b]
                    .partial_cmp(&vec_scores[a])
                    .unwrap_or(std::cmp::Ordering::Equal)
            });

            let mut rrf_scores = vec![0.0f32; self.docs.len()];
            for (rank, &idx) in bm25_rank_order.iter().enumerate() {
                rrf_scores[idx] += 1.0 / (20.0 + rank as f32) + bm25_scores[idx] * 0.05;
            }
            for (rank, &idx) in vec_rank_order.iter().enumerate() {
                rrf_scores[idx] += 0.75 / (20.0 + rank as f32) + vec_scores[idx] * 0.25;
            }

            let mut out = Vec::new();
            for (idx, doc) in self.docs.iter().enumerate() {
                if rrf_scores[idx] <= 0.0 {
                    continue;
                }
                if let Some(c) = cat_filter {
                    if doc.category != c {
                        continue;
                    }
                }
                out.push(SearchHit {
                    doc: doc.clone(),
                    score: rrf_scores[idx],
                    match_snippet: extract_snippet(&doc.ocr_text, &q_tokens)
                        .unwrap_or_else(|| doc.summary.clone()),
                });
            }
            out
        };

        // Apply requested sort order
        match sort_order {
            SortOrder::Relevance => {
                if trimmed.is_empty() {
                    hits.sort_by(|a, b| b.doc.created_at_ms.cmp(&a.doc.created_at_ms));
                } else {
                    hits.sort_by(|a, b| {
                        b.score
                            .partial_cmp(&a.score)
                            .unwrap_or(std::cmp::Ordering::Equal)
                    });
                }
            }
            SortOrder::DateDesc => {
                hits.sort_by(|a, b| b.doc.created_at_ms.cmp(&a.doc.created_at_ms));
            }
            SortOrder::DateAsc => {
                hits.sort_by(|a, b| a.doc.created_at_ms.cmp(&b.doc.created_at_ms));
            }
            SortOrder::TitleAsc => {
                hits.sort_by(|a, b| {
                    a.doc
                        .title
                        .to_lowercase()
                        .cmp(&b.doc.title.to_lowercase())
                });
            }
            SortOrder::CategoryAsc => {
                hits.sort_by(|a, b| {
                    a.doc
                        .category
                        .cmp(&b.doc.category)
                        .then_with(|| b.doc.created_at_ms.cmp(&a.doc.created_at_ms))
                });
            }
            SortOrder::PagesDesc => {
                hits.sort_by(|a, b| b.doc.page_count.cmp(&a.doc.page_count));
            }
        }

        if limit > 0 && hits.len() > limit {
            hits.truncate(limit);
        }

        SearchResponse {
            hits,
            total_indexed: self.docs.len(),
            latency_us: start.elapsed().as_micros() as u64,
        }
    }

    pub fn stats(&self) -> EngineStats {
        let mut counts: HashMap<String, usize> = HashMap::new();
        for d in &self.docs {
            *counts.entry(d.category.clone()).or_insert(0) += 1;
        }
        let mut categories: Vec<(String, usize)> = counts.into_iter().collect();
        categories.sort_by(|a, b| b.1.cmp(&a.1));
        EngineStats {
            total_docs: self.docs.len(),
            total_terms: self.inverted.len(),
            total_trained_docs: self.ml_model.total_trained_docs,
            user_feedback_count: self.ml_model.user_feedback_count,
            categories,
        }
    }

    pub fn predict_category(&self, text: &str) -> CategoryPrediction {
        self.ml_model.predict_category(text)
    }

    /// Unsupervised clustering & automatic category naming over all indexed documents.
    /// Discovers emergent category names directly from the user's files (no fixed categories).
    pub fn auto_discover_categories(&mut self) -> EngineStats {
        let n = self.docs.len();
        if n == 0 {
            return self.stats();
        }

        // 1. Greedy cosine clustering over document embeddings
        let mut assigned = vec![false; n];
        let mut clusters: Vec<Vec<usize>> = Vec::new();
        for i in 0..n {
            if assigned[i] {
                continue;
            }
            assigned[i] = true;
            let mut cluster = vec![i];
            for j in (i + 1)..n {
                if !assigned[j] {
                    let sim = dot_product(&self.docs[i].embedding, &self.docs[j].embedding);
                    if sim >= 0.26 {
                        assigned[j] = true;
                        cluster.push(j);
                    }
                }
            }
            clusters.push(cluster);
        }

        // 2. Global document frequency for TF-IDF cluster naming
        let mut global_df: HashMap<String, usize> = HashMap::new();
        let doc_tokens: Vec<Vec<String>> = self
            .docs
            .iter()
            .map(|d| {
                let combined = format!("{} {}", d.title, d.ocr_text);
                tokenize(&combined)
                    .into_iter()
                    .filter(|t| t.len() >= 3 && !is_stopword(t) && !t.chars().all(|c| c.is_ascii_digit()))
                    .collect()
            })
            .collect();

        for toks in &doc_tokens {
            let mut seen = std::collections::HashSet::new();
            for t in toks {
                if seen.insert(t.clone()) {
                    *global_df.entry(t.clone()).or_insert(0) += 1;
                }
            }
        }

        // 3. Name each cluster by its top 1-2 discriminative TF-IDF keywords
        for cluster in clusters {
            let mut cluster_tf: HashMap<String, f32> = HashMap::new();
            for &idx in &cluster {
                for t in &doc_tokens[idx] {
                    *cluster_tf.entry(t.clone()).or_insert(0.0) += 1.0;
                }
                for t in tokenize(&self.docs[idx].title) {
                    if t.len() >= 3 && !is_stopword(&t) && !t.chars().all(|c| c.is_ascii_digit()) {
                        *cluster_tf.entry(t).or_insert(0.0) += 2.0;
                    }
                }
            }

            let mut scored: Vec<(String, f32)> = cluster_tf
                .into_iter()
                .map(|(term, tf)| {
                    let df = *global_df.get(&term).unwrap_or(&1) as f32;
                    let idf = ((n as f32 + 1.0) / (df + 0.5)).ln().max(0.2);
                    (term, tf * idf)
                })
                .collect();
            scored.sort_by(|a, b| b.1.partial_cmp(&a.1).unwrap_or(std::cmp::Ordering::Equal));

            let cat_name = if scored.is_empty() {
                "General".to_string()
            } else {
                scored
                    .iter()
                    .take(2)
                    .map(|(w, _)| capitalize_word(w))
                    .collect::<Vec<_>>()
                    .join(" ")
            };

            for &idx in &cluster {
                self.docs[idx].category = cat_name.clone();
                self.docs[idx].category_confidence = 0.92;
            }
        }

        self.rebuild_index();
        self.save_to_disk();
        self.stats()
    }
}

fn capitalize_word(w: &str) -> String {
    let mut chars = w.chars();
    match chars.next() {
        None => String::new(),
        Some(first) => first.to_uppercase().collect::<String>() + chars.as_str(),
    }
}

fn is_stopword(w: &str) -> bool {
    matches!(
        w,
        "the" | "and" | "for" | "with" | "that" | "this" | "from" | "your" | "are" | "was"
            | "were" | "have" | "has" | "had" | "not" | "but" | "you" | "all" | "can" | "will"
            | "total" | "amount" | "date" | "page" | "scan" | "scanned" | "document" | "doc"
            | "due" | "via" | "inc" | "ltd" | "www" | "com" | "http" | "https"
    )
}

fn build_summary(ocr_text: &str, entities: &ExtractedEntities) -> String {
    let mut parts = Vec::new();
    if !entities.amounts.is_empty() {
        parts.push(format!("Amounts: {}", entities.amounts.join(", ")));
    }
    if !entities.dates.is_empty() {
        parts.push(format!("Dates: {}", entities.dates.join(", ")));
    }
    let clean: String = ocr_text.split_whitespace().collect::<Vec<_>>().join(" ");
    let preview: String = clean.chars().take(120).collect();
    if !preview.is_empty() {
        parts.push(preview);
    }
    parts.join(" • ")
}

fn extract_snippet(text: &str, q_tokens: &[String]) -> Option<String> {
    if text.is_empty() || q_tokens.is_empty() {
        return None;
    }
    let lower = text.to_lowercase();
    for qt in q_tokens {
        if let Some(pos) = lower.find(qt.as_str()) {
            let start = pos.saturating_sub(40);
            let mut safe_start = start;
            while safe_start > 0 && !text.is_char_boundary(safe_start) {
                safe_start -= 1;
            }
            let mut end = (pos + qt.len() + 80).min(text.len());
            while end < text.len() && !text.is_char_boundary(end) {
                end += 1;
            }
            return Some(format!("...{}...", text[safe_start..end].trim()));
        }
    }
    None
}

/// Fast O(N) Damerau-Levenshtein check (insert, delete, substitute, or adjacent transposition <= 1).
fn edit_distance_le_1(a: &str, b: &str) -> bool {
    let ac: Vec<char> = a.chars().collect();
    let bc: Vec<char> = b.chars().collect();
    let la = ac.len();
    let lb = bc.len();
    if (la as isize - lb as isize).abs() > 1 {
        return false;
    }
    let (mut i, mut j, mut edits) = (0, 0, 0);
    while i < la && j < lb {
        if ac[i] == bc[j] {
            i += 1;
            j += 1;
        } else {
            edits += 1;
            if edits > 1 {
                return false;
            }
            if la == lb && i + 1 < la && j + 1 < lb && ac[i] == bc[j + 1] && ac[i + 1] == bc[j] {
                i += 2;
                j += 2;
            } else if la > lb {
                i += 1;
            } else if lb > la {
                j += 1;
            } else {
                i += 1;
                j += 1;
            }
        }
    }
    if i < la || j < lb {
        edits += 1;
    }
    edits <= 1
}

use serde::{Deserialize, Serialize};
use std::collections::HashMap;

pub const EMBED_DIM: usize = 256;

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct ExtractedEntities {
    pub dates: Vec<String>,
    pub amounts: Vec<String>,
    pub emails: Vec<String>,
    pub phones: Vec<String>,
    pub ids: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CategoryPrediction {
    pub category: String,
    pub confidence: f32,
    pub runner_up: Option<String>,
    pub suggested_tags: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CategoryCentroid {
    pub sum_vec: Vec<f32>,
    pub doc_count: u32,
    pub top_terms: HashMap<String, f32>,
}

impl CategoryCentroid {
    fn new() -> Self {
        Self {
            sum_vec: vec![0.0; EMBED_DIM],
            doc_count: 0,
            top_terms: HashMap::new(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct UserMlModel {
    pub centroids: HashMap<String, CategoryCentroid>,
    pub total_trained_docs: u32,
    pub user_feedback_count: u32,
}

impl Default for UserMlModel {
    fn default() -> Self {
        let mut model = Self {
            centroids: HashMap::new(),
            total_trained_docs: 0,
            user_feedback_count: 0,
        };
        model.seed_priors();
        model
    }
}

impl UserMlModel {
    /// Seeds lightweight prior prototypes so classification works on first launch,
    /// while user scans & corrections quickly dominate as weight accumulates.
    fn seed_priors(&mut self) {
        let seeds: [(&str, &str); 6] = [
            (
                "Receipts & Invoices",
                "invoice receipt total subtotal tax gst vat amount due paid cash card merchant store bill order payment",
            ),
            (
                "IDs & Cards",
                "passport license identity card national id birth date expiry issued republic driving permit visa",
            ),
            (
                "Contracts & Legal",
                "agreement contract terms conditions party hereby witness signature lease nda clause legal liability",
            ),
            (
                "Notes & Whiteboard",
                "meeting notes agenda todo action items brainstorm lecture summary diagram points reminder",
            ),
            (
                "Medical & Health",
                "prescription patient diagnosis clinic hospital doctor pharmacy dosage lab report blood test medical",
            ),
            (
                "Academic & Books",
                "chapter abstract theorem reference university research paper journal bibliography figure equation",
            ),
        ];

        for (cat, text) in seeds {
            let emb = embed_text(text);
            let mut c = CategoryCentroid::new();
            for i in 0..EMBED_DIM {
                c.sum_vec[i] = emb[i] * 0.6;
            }
            c.doc_count = 1;
            for tok in tokenize(text) {
                *c.top_terms.entry(tok).or_insert(0.0) += 0.5;
            }
            self.centroids.insert(cat.to_string(), c);
        }
    }

    /// Incrementally trains the local ML model on user-supplied document text, category, and tags.
    pub fn train_on_document(
        &mut self,
        text: &str,
        category: &str,
        tags: &[String],
        is_user_correction: bool,
    ) {
        let cat = if category.trim().is_empty() {
            "Uncategorized"
        } else {
            category.trim()
        };

        let mut combined = String::with_capacity(text.len() + 64);
        combined.push_str(text);
        for t in tags {
            combined.push(' ');
            combined.push_str(t);
            combined.push(' ');
            combined.push_str(t); // boost user tags
        }

        let emb = embed_text(&combined);
        let weight = if is_user_correction { 2.5 } else { 1.0 };

        let entry = self
            .centroids
            .entry(cat.to_string())
            .or_insert_with(CategoryCentroid::new);

        for i in 0..EMBED_DIM {
            entry.sum_vec[i] += emb[i] * weight;
        }
        entry.doc_count += 1;

        for tok in tokenize(&combined) {
            if tok.len() >= 3 {
                *entry.top_terms.entry(tok).or_insert(0.0) += weight;
            }
        }
        // Keep top_terms bounded for memory/speed
        if entry.top_terms.len() > 256 {
            let mut pairs: Vec<(String, f32)> = entry.top_terms.drain().collect();
            pairs.sort_by(|a, b| b.1.partial_cmp(&a.1).unwrap_or(std::cmp::Ordering::Equal));
            pairs.truncate(160);
            entry.top_terms = pairs.into_iter().collect();
        }

        self.total_trained_docs += 1;
        if is_user_correction {
            self.user_feedback_count += 1;
        }
    }

    /// Predicts the most likely category and suggested tags for a scanned document.
    pub fn predict_category(&self, text: &str) -> CategoryPrediction {
        let emb = embed_text(text);
        let mut scores: Vec<(String, f32)> = self
            .centroids
            .iter()
            .map(|(cat, c)| {
                let norm = l2_norm(&c.sum_vec);
                let sim = if norm > 1e-6 {
                    dot_product(&emb, &c.sum_vec) / norm
                } else {
                    0.0
                };
                (cat.clone(), sim)
            })
            .collect();

        scores.sort_by(|a, b| b.1.partial_cmp(&a.1).unwrap_or(std::cmp::Ordering::Equal));

        let best = scores
            .first()
            .cloned()
            .unwrap_or_else(|| ("General".to_string(), 0.0));
        let runner_up = scores.get(1).map(|(c, _)| c.clone());
        let confidence = ((best.1 + 1.0) * 0.5).clamp(0.0, 0.99);

        let mut tag_candidates: Vec<(String, f32)> = Vec::new();
        if let Some(c) = self.centroids.get(&best.0) {
            let doc_tokens = tokenize(text);
            for tok in doc_tokens {
                if let Some(&w) = c.top_terms.get(&tok) {
                    tag_candidates.push((tok, w));
                }
            }
        }
        tag_candidates.sort_by(|a, b| b.1.partial_cmp(&a.1).unwrap_or(std::cmp::Ordering::Equal));
        let mut suggested_tags = Vec::new();
        for (t, _) in tag_candidates {
            if !suggested_tags.contains(&t) {
                suggested_tags.push(t);
            }
            if suggested_tags.len() >= 4 {
                break;
            }
        }

        CategoryPrediction {
            category: best.0,
            confidence,
            runner_up,
            suggested_tags,
        }
    }
}

/// Tokenizes text into lowercase alphanumeric words.
pub fn tokenize(text: &str) -> Vec<String> {
    let mut tokens = Vec::new();
    let mut cur = String::new();
    for ch in text.chars() {
        if ch.is_alphanumeric() {
            for lc in ch.to_lowercase() {
                cur.push(lc);
            }
        } else if !cur.is_empty() {
            tokens.push(std::mem::take(&mut cur));
        }
    }
    if !cur.is_empty() {
        tokens.push(cur);
    }
    tokens
}

#[inline]
fn fnv1a_64(bytes: &[u8]) -> u64 {
    let mut hash: u64 = 0xcbf29ce484222325;
    for &b in bytes {
        hash ^= b as u64;
        hash = hash.wrapping_mul(0x100000001b3);
    }
    hash
}

/// Generates a 256-dim L2-normalized dense embedding using signed feature hashing
/// over word unigrams, word bigrams, and character 4-grams.
pub fn embed_text(text: &str) -> Vec<f32> {
    let mut vec = vec![0.0f32; EMBED_DIM];
    let tokens = tokenize(text);
    if tokens.is_empty() {
        return vec;
    }

    let mut tf: HashMap<u64, f32> = HashMap::new();

    for (idx, tok) in tokens.iter().enumerate() {
        // Word unigram (weight 1.5)
        let h1 = fnv1a_64(tok.as_bytes());
        *tf.entry(h1).or_insert(0.0) += 1.5;

        // Word bigram (weight 1.2)
        if idx + 1 < tokens.len() {
            let mut bi = String::with_capacity(tok.len() + 1 + tokens[idx + 1].len());
            bi.push_str(tok);
            bi.push('_');
            bi.push_str(&tokens[idx + 1]);
            let h2 = fnv1a_64(bi.as_bytes());
            *tf.entry(h2).or_insert(0.0) += 1.2;
        }

        // Character 4-grams for morphological/typo resilience
        let bytes = tok.as_bytes();
        if bytes.len() >= 4 {
            for win in bytes.windows(4) {
                let h3 = fnv1a_64(win);
                *tf.entry(h3).or_insert(0.0) += 0.4;
            }
        }
    }

    for (h, count) in tf {
        let bucket = (h as usize) % EMBED_DIM;
        let sign = if (h >> 63) == 0 { 1.0f32 } else { -1.0f32 };
        let val = (1.0 + count.ln()) * sign;
        vec[bucket] += val;
    }

    let norm = l2_norm(&vec);
    if norm > 1e-6 {
        for v in &mut vec {
            *v /= norm;
        }
    }
    vec
}

#[inline]
pub fn dot_product(a: &[f32], b: &[f32]) -> f32 {
    a.iter().zip(b.iter()).map(|(x, y)| x * y).sum()
}

#[inline]
pub fn l2_norm(a: &[f32]) -> f32 {
    dot_product(a, a).sqrt()
}

/// Fast pure-Rust entity extractor for receipts, invoices, IDs, and contacts.
pub fn extract_entities(text: &str) -> ExtractedEntities {
    let mut out = ExtractedEntities::default();
    for raw in text.split_whitespace() {
        let tok = raw.trim_matches(|c: char| !c.is_alphanumeric() && c != '@' && c != '.' && c != '-' && c != '/' && c != '$' && c != '€' && c != '£' && c != '₹' && c != '+');
        if tok.is_empty() {
            continue;
        }

        // Emails
        if tok.contains('@') && tok.contains('.') && tok.len() >= 5 {
            push_unique(&mut out.emails, tok.to_string(), 5);
            continue;
        }

        // Currency amounts
        if (tok.starts_with('$') || tok.starts_with('€') || tok.starts_with('£') || tok.starts_with('₹'))
            && tok.chars().skip(1).any(|c| c.is_ascii_digit())
        {
            push_unique(&mut out.amounts, tok.to_string(), 8);
            continue;
        }

        // Dates like YYYY-MM-DD or DD/MM/YYYY
        if (tok.contains('/') || tok.contains('-'))
            && tok.len() >= 8
            && tok.len() <= 12
            && tok.chars().filter(|c| c.is_ascii_digit()).count() >= 6
        {
            push_unique(&mut out.dates, tok.to_string(), 5);
            continue;
        }

        // Phone numbers
        let digits = tok.chars().filter(|c| c.is_ascii_digit()).count();
        if digits >= 9 && digits <= 15 && (tok.starts_with('+') || tok.contains('-')) {
            push_unique(&mut out.phones, tok.to_string(), 5);
            continue;
        }

        // Alphanumeric IDs (e.g. INV-2026-001, A1234567)
        let has_alpha = tok.chars().any(|c| c.is_ascii_alphabetic());
        let has_digit = tok.chars().any(|c| c.is_ascii_digit());
        if has_alpha && has_digit && tok.len() >= 6 && tok.len() <= 24 {
            push_unique(&mut out.ids, tok.to_string(), 5);
        }
    }
    out
}

fn push_unique(vec: &mut Vec<String>, val: String, max_len: usize) {
    if vec.len() < max_len && !vec.contains(&val) {
        vec.push(val);
    }
}

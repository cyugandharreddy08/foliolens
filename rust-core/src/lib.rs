pub mod image_proc;
pub mod ml_engine;
pub mod search_index;

use image_proc::{detect_document_quad, warp_and_enhance, FilterMode, Point2D, Quad};
use jni::objects::{JByteArray, JClass, JFloatArray, JString};
use jni::sys::{jboolean, jint, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use search_index::{DocumentInput, ScanEngine, SortOrder};
use std::path::Path;
use std::sync::{Mutex, OnceLock};

static ENGINE: OnceLock<Mutex<ScanEngine>> = OnceLock::new();

fn get_engine() -> &'static Mutex<ScanEngine> {
    ENGINE.get_or_init(|| Mutex::new(ScanEngine::default()))
}

fn jstr_to_string(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s)
        .map(|js| js.to_string_lossy().into_owned())
        .unwrap_or_default()
}

fn to_jstring<'local>(env: &mut JNIEnv<'local>, s: &str) -> JString<'local> {
    env.new_string(s)
        .unwrap_or_else(|_| env.new_string("{}").expect("empty jstring"))
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_initEngine<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    data_dir: JString<'local>,
) -> JString<'local> {
    let dir_str = jstr_to_string(&mut env, &data_dir);
    let engine = if dir_str.is_empty() {
        ScanEngine::default()
    } else {
        ScanEngine::new(Some(Path::new(&dir_str)))
    };

    if let Some(cell) = ENGINE.get() {
        if let Ok(mut guard) = cell.lock() {
            *guard = engine;
        }
    } else {
        let _ = ENGINE.set(Mutex::new(engine));
    }

    let stats_json = get_engine()
        .lock()
        .ok()
        .and_then(|g| serde_json::to_string(&g.stats()).ok())
        .unwrap_or_else(|| "{}".to_string());

    to_jstring(&mut env, &stats_json)
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_detectQuad<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    rgba: JByteArray<'local>,
    width: jint,
    height: jint,
) -> JFloatArray<'local> {
    let w = width.max(0) as usize;
    let h = height.max(0) as usize;
    let quad = match env.convert_byte_array(&rgba) {
        Ok(bytes) => detect_document_quad(&bytes, w, h),
        Err(_) => Quad::default(),
    };

    let coords = [
        quad.tl.x, quad.tl.y, quad.tr.x, quad.tr.y, quad.br.x, quad.br.y, quad.bl.x, quad.bl.y,
    ];
    let arr = env.new_float_array(8).expect("float array");
    let _ = env.set_float_array_region(&arr, 0, &coords);
    arr
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_warpAndEnhance<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    rgba: JByteArray<'local>,
    src_w: jint,
    src_h: jint,
    quad_coords: JFloatArray<'local>,
    out_w: jint,
    out_h: jint,
    filter_mode: jint,
) -> JByteArray<'local> {
    let sw = src_w.max(2) as usize;
    let sh = src_h.max(2) as usize;
    let ow = out_w.max(2) as usize;
    let oh = out_h.max(2) as usize;

    let mut q_buf = [0.0f32; 8];
    let quad = if env.get_float_array_region(&quad_coords, 0, &mut q_buf).is_ok() {
        Quad {
            tl: Point2D { x: q_buf[0], y: q_buf[1] },
            tr: Point2D { x: q_buf[2], y: q_buf[3] },
            br: Point2D { x: q_buf[4], y: q_buf[5] },
            bl: Point2D { x: q_buf[6], y: q_buf[7] },
        }
    } else {
        Quad::default()
    };

    let out_bytes = match env.convert_byte_array(&rgba) {
        Ok(bytes) => warp_and_enhance(&bytes, sw, sh, quad, ow, oh, FilterMode::from_i32(filter_mode)),
        Err(_) => vec![255u8; ow * oh * 4],
    };

    env.byte_array_from_slice(&out_bytes)
        .unwrap_or_else(|_| env.new_byte_array(0).expect("empty byte array"))
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_upsertDocument<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    doc_json: JString<'local>,
) -> JString<'local> {
    let json = jstr_to_string(&mut env, &doc_json);
    let res = match serde_json::from_str::<DocumentInput>(&json) {
        Ok(input) => {
            if let Ok(mut guard) = get_engine().lock() {
                let rec = guard.upsert_document(input);
                serde_json::to_string(&rec).unwrap_or_else(|_| "{}".to_string())
            } else {
                "{}".to_string()
            }
        }
        Err(e) => format!("{{\"error\":\"{}\"}}", e),
    };
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_trainFeedback<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    doc_id: JString<'local>,
    category: JString<'local>,
    tags_json: JString<'local>,
    new_title: JString<'local>,
) -> JString<'local> {
    let id = jstr_to_string(&mut env, &doc_id);
    let cat = jstr_to_string(&mut env, &category);
    let tags_str = jstr_to_string(&mut env, &tags_json);
    let title_str = jstr_to_string(&mut env, &new_title);
    let tags: Vec<String> = serde_json::from_str(&tags_str).unwrap_or_default();
    let title_opt = if title_str.trim().is_empty() {
        None
    } else {
        Some(title_str)
    };

    let res = if let Ok(mut guard) = get_engine().lock() {
        guard
            .train_feedback(&id, &cat, tags, title_opt)
            .and_then(|r| serde_json::to_string(&r).ok())
            .unwrap_or_else(|| "{}".to_string())
    } else {
        "{}".to_string()
    };
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_deleteDocument<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    doc_id: JString<'local>,
) -> jboolean {
    let id = jstr_to_string(&mut env, &doc_id);
    let ok = get_engine()
        .lock()
        .map(|mut g| g.delete_document(&id))
        .unwrap_or(false);
    if ok {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_searchDocuments<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    query: JString<'local>,
    category: JString<'local>,
    sort_order: jint,
    limit: jint,
) -> JString<'local> {
    let q = jstr_to_string(&mut env, &query);
    let cat = jstr_to_string(&mut env, &category);
    let lim = limit.max(0) as usize;
    let res = if let Ok(guard) = get_engine().lock() {
        let resp = guard.search(&q, Some(&cat), SortOrder::from_i32(sort_order), lim);
        serde_json::to_string(&resp).unwrap_or_else(|_| "{}".to_string())
    } else {
        "{}".to_string()
    };
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_predictCategory<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    text: JString<'local>,
) -> JString<'local> {
    let t = jstr_to_string(&mut env, &text);
    let res = if let Ok(guard) = get_engine().lock() {
        let pred = guard.predict_category(&t);
        serde_json::to_string(&pred).unwrap_or_else(|_| "{}".to_string())
    } else {
        "{}".to_string()
    };
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_getEngineStats<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    let res = if let Ok(guard) = get_engine().lock() {
        serde_json::to_string(&guard.stats()).unwrap_or_else(|_| "{}".to_string())
    } else {
        "{}".to_string()
    };
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_scanforge_ai_rust_RustBridge_autoDiscoverCategories<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    let res = if let Ok(mut guard) = get_engine().lock() {
        serde_json::to_string(&guard.auto_discover_categories()).unwrap_or_else(|_| "{}".to_string())
    } else {
        "{}".to_string()
    };
    to_jstring(&mut env, &res)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_quad_detection_and_warp() {
        let w = 120usize;
        let h = 160usize;
        let mut rgba = vec![30u8; w * h * 4];
        // Draw a bright white document sheet in the center
        for y in 20..140 {
            for x in 15..105 {
                let i = (y * w + x) * 4;
                rgba[i] = 245;
                rgba[i + 1] = 245;
                rgba[i + 2] = 245;
                rgba[i + 3] = 255;
            }
        }
        let quad = detect_document_quad(&rgba, w, h);
        assert!(quad.tl.x < 0.25 && quad.tl.y < 0.25);
        assert!(quad.br.x > 0.75 && quad.br.y > 0.75);

        let warped = warp_and_enhance(&rgba, w, h, quad, 80, 100, FilterMode::MagicColor);
        assert_eq!(warped.len(), 80 * 100 * 4);

        let bin = warp_and_enhance(&rgba, w, h, quad, 80, 100, FilterMode::Binarize);
        assert_eq!(bin.len(), 80 * 100 * 4);
    }

    #[test]
    fn test_local_ml_learns_from_user_data_and_search_sorts() {
        let mut engine = ScanEngine::default();

        engine.upsert_document(DocumentInput {
            id: "doc1".into(),
            title: "Acme Cloud Invoice".into(),
            category: None,
            tags: vec![],
            ocr_text: "Invoice INV-2026-8841 Total $499.00 due 2026-12-01 billing@acme.io".into(),
            created_at_ms: 1000,
            page_count: 2,
            size_bytes: 20480,
            thumbnail_path: "/tmp/1.png".into(),
            page_paths: vec!["/tmp/1.png".into()],
            embedding: vec![],
        });

        engine.upsert_document(DocumentInput {
            id: "doc2".into(),
            title: "Quantum Physics Notes".into(),
            category: Some("University Research".into()),
            tags: vec!["quantum".into(), "hamiltonian".into()],
            ocr_text: "Schrodinger equation eigenvalue spectrum lecture notes".into(),
            created_at_ms: 2000,
            page_count: 5,
            size_bytes: 51200,
            thumbnail_path: "/tmp/2.png".into(),
            page_paths: vec!["/tmp/2.png".into()],
            embedding: vec![],
        });

        // Verify local ML learned the user's custom "University Research" category!
        let pred = engine.predict_category("eigenvalue hamiltonian lecture notes");
        assert_eq!(pred.category, "University Research");

        // Verify hybrid search + fuzzy typo tolerance ("invioce" -> "invoice")
        let res = engine.search("invioce", None, SortOrder::Relevance, 10);
        assert_eq!(res.hits.len(), 1);
        assert_eq!(res.hits[0].doc.id, "doc1");
        assert!(!res.hits[0].doc.entities.amounts.is_empty());

        // Verify sorting by PagesDesc
        let all_sorted = engine.search("", None, SortOrder::PagesDesc, 10);
        assert_eq!(all_sorted.hits[0].doc.id, "doc2");
        assert_eq!(all_sorted.hits[1].doc.id, "doc1");
    }
}

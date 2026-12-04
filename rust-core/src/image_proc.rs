use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq)]
pub struct Point2D {
    pub x: f32,
    pub y: f32,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq)]
pub struct Quad {
    pub tl: Point2D,
    pub tr: Point2D,
    pub br: Point2D,
    pub bl: Point2D,
}

impl Default for Quad {
    fn default() -> Self {
        Self {
            tl: Point2D { x: 0.08, y: 0.08 },
            tr: Point2D { x: 0.92, y: 0.08 },
            br: Point2D { x: 0.92, y: 0.92 },
            bl: Point2D { x: 0.08, y: 0.92 },
        }
    }
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum FilterMode {
    Original = 0,
    MagicColor = 1,
    Binarize = 2,
    Grayscale = 3,
}

impl FilterMode {
    pub fn from_i32(v: i32) -> Self {
        match v {
            1 => Self::MagicColor,
            2 => Self::Binarize,
            3 => Self::Grayscale,
            _ => Self::Original,
        }
    }
}

/// Fast, noise-resilient 4-corner document detector:
/// 1. Downsamples & applies Gaussian smoothing to suppress desk/background texture.
/// 2. Segments the dominant page region via Otsu thresholding + largest connected component
///    (with Sobel-edge fallback for low-contrast or dark-on-light documents).
/// 3. Extracts the outer contour, computes its Convex Hull, and selects the 4 corners
///    (TL, TR, BR, BL) via Douglas-Peucker / extreme-projection on the clean hull.
pub fn detect_document_quad(rgba: &[u8], width: usize, height: usize) -> Quad {
    if width < 16 || height < 16 || rgba.len() < width * height * 4 {
        return Quad::default();
    }

    let max_dim = 192usize;
    let scale = (width.max(height) as f32 / max_dim as f32).max(1.0);
    let dw = ((width as f32 / scale).round() as usize).max(24);
    let dh = ((height as f32 / scale).round() as usize).max(24);

    let mut gray = vec![0u8; dw * dh];
    for y in 0..dh {
        let sy = ((y as f32 * height as f32) / dh as f32) as usize;
        let sy = sy.min(height - 1);
        for x in 0..dw {
            let sx = ((x as f32 * width as f32) / dw as f32) as usize;
            let sx = sx.min(width - 1);
            let idx = (sy * width + sx) * 4;
            let r = rgba[idx] as u32;
            let g = rgba[idx + 1] as u32;
            let b = rgba[idx + 2] as u32;
            gray[y * dw + x] = ((77 * r + 150 * g + 29 * b) >> 8) as u8;
        }
    }

    // 2x 3x3 Gaussian blur to suppress fine desk/paper text noise
    let blurred = gaussian_blur_3x3(&gaussian_blur_3x3(&gray, dw, dh), dw, dh);

    // Try Otsu bright-page connected-component segmentation first
    let otsu = otsu_threshold(&blurred);
    let mask: Vec<bool> = blurred.iter().map(|&v| v >= otsu).collect();
    if let Some(quad) = quad_from_largest_component(&mask, dw, dh) {
        let area = polygon_area(&[quad.tl, quad.tr, quad.br, quad.bl]);
        if (0.10..=0.94).contains(&area) {
            return quad;
        }
    }

    // Fallback: Sobel gradient magnitude + extreme-corner projection on strong edges
    let mut grad = vec![0u16; dw * dh];
    let mut sum_grad: u64 = 0;
    let mut count: u64 = 0;
    for y in 1..(dh - 1) {
        for x in 1..(dw - 1) {
            let p00 = blurred[(y - 1) * dw + (x - 1)] as i32;
            let p01 = blurred[(y - 1) * dw + x] as i32;
            let p02 = blurred[(y - 1) * dw + (x + 1)] as i32;
            let p10 = blurred[y * dw + (x - 1)] as i32;
            let p12 = blurred[y * dw + (x + 1)] as i32;
            let p20 = blurred[(y + 1) * dw + (x - 1)] as i32;
            let p21 = blurred[(y + 1) * dw + x] as i32;
            let p22 = blurred[(y + 1) * dw + (x + 1)] as i32;

            let gx = -p00 + p02 - 2 * p10 + 2 * p12 - p20 + p22;
            let gy = -p00 - 2 * p01 - p02 + p20 + 2 * p21 + p22;
            let mag = (gx.abs() + gy.abs()) as u16;
            grad[y * dw + x] = mag;
            sum_grad += mag as u64;
            count += 1;
        }
    }

    if count == 0 {
        return Quad::default();
    }

    let mean_grad = (sum_grad / count) as u16;
    let thresh = (mean_grad * 2).max(40);
    let mut edge_pts = Vec::new();
    let margin_x = (dw / 40).max(2);
    let margin_y = (dh / 40).max(2);
    for y in margin_y..(dh - margin_y) {
        for x in margin_x..(dw - margin_x) {
            if grad[y * dw + x] >= thresh {
                edge_pts.push((x as i32, y as i32));
            }
        }
    }

    if edge_pts.len() < 24 {
        return Quad::default();
    }

    let hull = convex_hull(&edge_pts);
    let q = quad_from_hull(&hull, dw, dh);
    let area = polygon_area(&[q.tl, q.tr, q.br, q.bl]);
    if area < 0.10 {
        Quad::default()
    } else {
        q
    }
}

fn gaussian_blur_3x3(src: &[u8], w: usize, h: usize) -> Vec<u8> {
    let mut dst = src.to_vec();
    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let sum = src[(y - 1) * w + (x - 1)] as u32
                + 2 * src[(y - 1) * w + x] as u32
                + src[(y - 1) * w + (x + 1)] as u32
                + 2 * src[y * w + (x - 1)] as u32
                + 4 * src[y * w + x] as u32
                + 2 * src[y * w + (x + 1)] as u32
                + src[(y + 1) * w + (x - 1)] as u32
                + 2 * src[(y + 1) * w + x] as u32
                + src[(y + 1) * w + (x + 1)] as u32;
            dst[y * w + x] = (sum >> 4) as u8;
        }
    }
    dst
}

fn otsu_threshold(gray: &[u8]) -> u8 {
    let mut hist = [0u32; 256];
    for &v in gray {
        hist[v as usize] += 1;
    }
    let total = gray.len() as f64;
    let mut sum_all = 0.0f64;
    for (i, &c) in hist.iter().enumerate() {
        sum_all += i as f64 * c as f64;
    }
    let mut sum_b = 0.0f64;
    let mut w_b = 0.0f64;
    let mut max_var = -1.0f64;
    let mut best_t = 128u8;
    for (t, &c) in hist.iter().enumerate() {
        w_b += c as f64;
        if w_b == 0.0 {
            continue;
        }
        let w_f = total - w_b;
        if w_f == 0.0 {
            break;
        }
        sum_b += t as f64 * c as f64;
        let m_b = sum_b / w_b;
        let m_f = (sum_all - sum_b) / w_f;
        let var_between = w_b * w_f * (m_b - m_f) * (m_b - m_f);
        if var_between > max_var {
            max_var = var_between;
            best_t = t as u8;
        }
    }
    best_t
}

fn quad_from_largest_component(mask: &[bool], w: usize, h: usize) -> Option<Quad> {
    let mut visited = vec![false; w * h];
    let mut best_comp: Vec<(i32, i32)> = Vec::new();
    let mut queue = Vec::new();

    for sy in 1..(h - 1) {
        for sx in 1..(w - 1) {
            let start = sy * w + sx;
            if !mask[start] || visited[start] {
                continue;
            }
            visited[start] = true;
            queue.clear();
            queue.push((sx, sy));
            let mut comp_boundary = Vec::new();
            let mut comp_size = 0usize;
            let mut head = 0usize;

            while head < queue.len() {
                let (x, y) = queue[head];
                head += 1;
                comp_size += 1;
                let mut is_boundary = false;
                for (nx, ny) in [
                    (x.wrapping_sub(1), y),
                    (x + 1, y),
                    (x, y.wrapping_sub(1)),
                    (x, y + 1),
                ] {
                    if nx >= w || ny >= h || !mask[ny * w + nx] {
                        is_boundary = true;
                    } else if !visited[ny * w + nx] {
                        visited[ny * w + nx] = true;
                        queue.push((nx, ny));
                    }
                }
                if is_boundary {
                    comp_boundary.push((x as i32, y as i32));
                }
            }

            if comp_size > (w * h) / 12 && comp_boundary.len() > best_comp.len() {
                best_comp = comp_boundary;
            }
        }
    }

    if best_comp.len() < 16 {
        return None;
    }
    let hull = convex_hull(&best_comp);
    if hull.len() < 4 {
        return None;
    }
    Some(quad_from_hull(&hull, w, h))
}

fn convex_hull(pts: &[(i32, i32)]) -> Vec<(i32, i32)> {
    let mut p = pts.to_vec();
    p.sort_unstable();
    p.dedup();
    if p.len() <= 3 {
        return p;
    }
    let cross = |o: (i32, i32), a: (i32, i32), b: (i32, i32)| -> i64 {
        (a.0 - o.0) as i64 * (b.1 - o.1) as i64 - (a.1 - o.1) as i64 * (b.0 - o.0) as i64
    };
    let mut lower = Vec::new();
    for &pt in &p {
        while lower.len() >= 2 && cross(lower[lower.len() - 2], lower[lower.len() - 1], pt) <= 0 {
            lower.pop();
        }
        lower.push(pt);
    }
    let mut upper = Vec::new();
    for &pt in p.iter().rev() {
        while upper.len() >= 2 && cross(upper[upper.len() - 2], upper[upper.len() - 1], pt) <= 0 {
            upper.pop();
        }
        upper.push(pt);
    }
    lower.pop();
    upper.pop();
    lower.extend(upper);
    lower
}

fn quad_from_hull(hull: &[(i32, i32)], w: usize, h: usize) -> Quad {
    let mut min_sum = i32::MAX;
    let mut max_sum = i32::MIN;
    let mut min_diff = i32::MAX;
    let mut max_diff = i32::MIN;

    let mut tl = (0i32, 0i32);
    let mut br = (w as i32 - 1, h as i32 - 1);
    let mut tr = (w as i32 - 1, 0i32);
    let mut bl = (0i32, h as i32 - 1);

    for &(x, y) in hull {
        let s = x + y;
        let d = x - y;
        if s < min_sum {
            min_sum = s;
            tl = (x, y);
        }
        if s > max_sum {
            max_sum = s;
            br = (x, y);
        }
        if d > max_diff {
            max_diff = d;
            tr = (x, y);
        }
        if d < min_diff {
            min_diff = d;
            bl = (x, y);
        }
    }

    let to_norm = |pt: (i32, i32)| Point2D {
        x: (pt.0 as f32 / (w - 1).max(1) as f32).clamp(0.0, 1.0),
        y: (pt.1 as f32 / (h - 1).max(1) as f32).clamp(0.0, 1.0),
    };

    Quad {
        tl: to_norm(tl),
        tr: to_norm(tr),
        br: to_norm(br),
        bl: to_norm(bl),
    }
}

fn polygon_area(pts: &[Point2D; 4]) -> f32 {
    let mut sum = 0.0f32;
    for i in 0..4 {
        let j = (i + 1) % 4;
        sum += pts[i].x * pts[j].y - pts[j].x * pts[i].y;
    }
    0.5 * sum.abs()
}

/// Computes 3x3 homography mapping destination rectangle (0..w, 0..h) -> source quad.
fn compute_homography(dst_w: f32, dst_h: f32, src: Quad, src_w: f32, src_h: f32) -> [f32; 9] {
    let dst_pts = [
        (0.0f64, 0.0f64),
        (dst_w as f64, 0.0f64),
        (dst_w as f64, dst_h as f64),
        (0.0f64, dst_h as f64),
    ];
    let src_pts = [
        ((src.tl.x * src_w) as f64, (src.tl.y * src_h) as f64),
        ((src.tr.x * src_w) as f64, (src.tr.y * src_h) as f64),
        ((src.br.x * src_w) as f64, (src.br.y * src_h) as f64),
        ((src.bl.x * src_w) as f64, (src.bl.y * src_h) as f64),
    ];

    let mut a = [[0.0f64; 9]; 8];
    for i in 0..4 {
        let (x, y) = dst_pts[i];
        let (u, v) = src_pts[i];
        a[2 * i] = [x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u];
        a[2 * i + 1] = [0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v];
    }

    // Gaussian elimination with partial pivoting
    for col in 0..8 {
        let mut pivot = col;
        let mut max_val = a[col][col].abs();
        for row in (col + 1)..8 {
            if a[row][col].abs() > max_val {
                max_val = a[row][col].abs();
                pivot = row;
            }
        }
        a.swap(col, pivot);
        let div = a[col][col];
        if div.abs() < 1e-10 {
            return [1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0];
        }
        for c in col..9 {
            a[col][c] /= div;
        }
        for row in 0..8 {
            if row != col {
                let factor = a[row][col];
                for c in col..9 {
                    a[row][c] -= factor * a[col][c];
                }
            }
        }
    }

    [
        a[0][8] as f32,
        a[1][8] as f32,
        a[2][8] as f32,
        a[3][8] as f32,
        a[4][8] as f32,
        a[5][8] as f32,
        a[6][8] as f32,
        a[7][8] as f32,
        1.0,
    ]
}

/// Perspective-warps the RGBA image using the given normalized Quad and applies
/// the requested enhancement filter.
pub fn warp_and_enhance(
    rgba: &[u8],
    src_w: usize,
    src_h: usize,
    quad: Quad,
    out_w: usize,
    out_h: usize,
    filter: FilterMode,
) -> Vec<u8> {
    if src_w < 2 || src_h < 2 || out_w < 2 || out_h < 2 || rgba.len() < src_w * src_h * 4 {
        return vec![255u8; out_w * out_h * 4];
    }

    let h = compute_homography(
        (out_w - 1) as f32,
        (out_h - 1) as f32,
        quad,
        (src_w - 1) as f32,
        (src_h - 1) as f32,
    );

    let mut out = vec![255u8; out_w * out_h * 4];
    let max_x = (src_w - 1) as f32;
    let max_y = (src_h - 1) as f32;

    for dy in 0..out_h {
        let fy = dy as f32;
        for dx in 0..out_w {
            let fx = dx as f32;
            let denom = h[6] * fx + h[7] * fy + h[8];
            let inv_d = if denom.abs() > 1e-6 { 1.0 / denom } else { 1.0 };
            let sx = ((h[0] * fx + h[1] * fy + h[2]) * inv_d).clamp(0.0, max_x);
            let sy = ((h[3] * fx + h[4] * fy + h[5]) * inv_d).clamp(0.0, max_y);

            let x0 = sx.floor() as usize;
            let y0 = sy.floor() as usize;
            let x1 = (x0 + 1).min(src_w - 1);
            let y1 = (y0 + 1).min(src_h - 1);
            let wx = sx - x0 as f32;
            let wy = sy - y0 as f32;

            let i00 = (y0 * src_w + x0) * 4;
            let i10 = (y0 * src_w + x1) * 4;
            let i01 = (y1 * src_w + x0) * 4;
            let i11 = (y1 * src_w + x1) * 4;

            let out_idx = (dy * out_w + dx) * 4;
            for c in 0..3 {
                let v00 = rgba[i00 + c] as f32;
                let v10 = rgba[i10 + c] as f32;
                let v01 = rgba[i01 + c] as f32;
                let v11 = rgba[i11 + c] as f32;
                let top = v00 + (v10 - v00) * wx;
                let bot = v01 + (v11 - v01) * wx;
                out[out_idx + c] = (top + (bot - top) * wy).round().clamp(0.0, 255.0) as u8;
            }
            out[out_idx + 3] = 255;
        }
    }

    match filter {
        FilterMode::Original => {}
        FilterMode::Grayscale => apply_grayscale(&mut out, out_w, out_h),
        FilterMode::Binarize => apply_adaptive_binarize(&mut out, out_w, out_h),
        FilterMode::MagicColor => apply_magic_color(&mut out, out_w, out_h),
    }

    out
}

fn apply_grayscale(rgba: &mut [u8], w: usize, h: usize) {
    let mut min_l = 255u8;
    let mut max_l = 0u8;
    for p in rgba.chunks_exact_mut(4).take(w * h) {
        let l = ((77 * p[0] as u32 + 150 * p[1] as u32 + 29 * p[2] as u32) >> 8) as u8;
        min_l = min_l.min(l);
        max_l = max_l.max(l);
        p[0] = l;
        p[1] = l;
        p[2] = l;
    }
    let range = (max_l as i32 - min_l as i32).max(1);
    if range < 240 && range > 20 {
        for p in rgba.chunks_exact_mut(4).take(w * h) {
            let stretched = (((p[0] as i32 - min_l as i32) * 255) / range).clamp(0, 255) as u8;
            p[0] = stretched;
            p[1] = stretched;
            p[2] = stretched;
        }
    }
}

/// O(W*H) Bradley-Roth integral-image adaptive thresholding for shadow-free text binarization.
fn apply_adaptive_binarize(rgba: &mut [u8], w: usize, h: usize) {
    let mut gray = vec![0u8; w * h];
    for (i, p) in rgba.chunks_exact(4).take(w * h).enumerate() {
        gray[i] = ((77 * p[0] as u32 + 150 * p[1] as u32 + 29 * p[2] as u32) >> 8) as u8;
    }

    let stride = w + 1;
    let mut integral = vec![0u64; (w + 1) * (h + 1)];
    for y in 0..h {
        let mut row_sum = 0u64;
        for x in 0..w {
            row_sum += gray[y * w + x] as u64;
            integral[(y + 1) * stride + (x + 1)] = integral[y * stride + (x + 1)] + row_sum;
        }
    }

    let radius = (w.min(h) / 24).clamp(8, 32);
    for y in 0..h {
        let y0 = y.saturating_sub(radius);
        let y1 = (y + radius).min(h - 1);
        for x in 0..w {
            let x0 = x.saturating_sub(radius);
            let x1 = (x + radius).min(w - 1);
            let count = ((x1 - x0 + 1) * (y1 - y0 + 1)) as u64;
            let sum = integral[(y1 + 1) * stride + (x1 + 1)]
                + integral[y0 * stride + x0]
                - integral[y0 * stride + (x1 + 1)]
                - integral[(y1 + 1) * stride + x0];

            let local_mean = sum / count;
            let val = if (gray[y * w + x] as u64) * 100 < local_mean * 86 {
                0u8
            } else {
                255u8
            };
            let idx = (y * w + x) * 4;
            rgba[idx] = val;
            rgba[idx + 1] = val;
            rgba[idx + 2] = val;
        }
    }
}

/// Shadow-removal & vivid document contrast enhancement ("Magic Color").
fn apply_magic_color(rgba: &mut [u8], w: usize, h: usize) {
    let mut gray = vec![0u8; w * h];
    for (i, p) in rgba.chunks_exact(4).take(w * h).enumerate() {
        gray[i] = ((77 * p[0] as u32 + 150 * p[1] as u32 + 29 * p[2] as u32) >> 8) as u8;
    }

    let stride = w + 1;
    let mut integral = vec![0u64; (w + 1) * (h + 1)];
    for y in 0..h {
        let mut row_sum = 0u64;
        for x in 0..w {
            row_sum += gray[y * w + x] as u64;
            integral[(y + 1) * stride + (x + 1)] = integral[y * stride + (x + 1)] + row_sum;
        }
    }

    let radius = (w.min(h) / 16).clamp(12, 48);
    for y in 0..h {
        let y0 = y.saturating_sub(radius);
        let y1 = (y + radius).min(h - 1);
        for x in 0..w {
            let x0 = x.saturating_sub(radius);
            let x1 = (x + radius).min(w - 1);
            let count = ((x1 - x0 + 1) * (y1 - y0 + 1)) as f32;
            let sum = (integral[(y1 + 1) * stride + (x1 + 1)]
                + integral[y0 * stride + x0]
                - integral[y0 * stride + (x1 + 1)]
                - integral[(y1 + 1) * stride + x0]) as f32;
            let bg = (sum / count).max(32.0);
            let gain = (245.0 / bg).clamp(0.85, 2.2);

            let idx = (y * w + x) * 4;
            for c in 0..3 {
                let v = rgba[idx + c] as f32 * gain;
                // Subtle S-curve contrast boost around midtones
                let norm = (v / 255.0).clamp(0.0, 1.0);
                let boosted = if norm > 0.85 {
                    1.0
                } else {
                    (norm * 1.08 - 0.04).clamp(0.0, 1.0)
                };
                rgba[idx + c] = (boosted * 255.0).round() as u8;
            }
        }
    }
}

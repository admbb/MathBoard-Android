#![allow(non_snake_case, non_camel_case_types)]
mod calculus;
use calculus::*;

use std::ffi::c_void;

// ============================================================================
// Minimal Zero-Dependency JNI C-ABI Definitions (aarch64-linux-android)
// ============================================================================

pub type jint = i32;
pub type jboolean = u8;
pub type jfloat = f32;
pub type jdouble = f64;
pub type jsize = jint;
pub type jobject = *mut c_void;
pub type jclass = jobject;
pub type jstring = jobject;
pub type jfloatArray = jobject;
pub type jdoubleArray = jobject;

#[repr(C)]
pub struct JNINativeInterface {
    pub reserved0: *mut c_void,
    pub reserved1: *mut c_void,
    pub reserved2: *mut c_void,
    pub reserved3: *mut c_void,
    pub _pad_4_to_162: [*mut c_void; 159],
    pub NewString: unsafe extern "C" fn(*mut JNIEnv, *const u16, jsize) -> jstring, // 163
    pub GetStringLength: unsafe extern "C" fn(*mut JNIEnv, jstring) -> jsize, // 164
    pub GetStringChars: unsafe extern "C" fn(*mut JNIEnv, jstring, *mut jboolean) -> *const u16, // 165
    pub ReleaseStringChars: unsafe extern "C" fn(*mut JNIEnv, jstring, *const u16), // 166
    pub _pad_167_to_170: [*mut c_void; 4],
    pub GetArrayLength: unsafe extern "C" fn(env: *mut JNIEnv, array: jobject) -> jsize,     // 171
    pub _pad_172_to_180: [*mut c_void; 9],
    pub NewFloatArray: unsafe extern "C" fn(env: *mut JNIEnv, len: jsize) -> jfloatArray, // 181
    pub NewDoubleArray: unsafe extern "C" fn(env: *mut JNIEnv, len: jsize) -> jdoubleArray, // 182
    pub _pad_183_to_188: [*mut c_void; 6],
    pub GetFloatArrayElements: unsafe extern "C" fn(
        env: *mut JNIEnv,
        array: jfloatArray,
        isCopy: *mut jboolean,
    ) -> *mut jfloat, // 189
    pub GetDoubleArrayElements: unsafe extern "C" fn(
        env: *mut JNIEnv,
        array: jdoubleArray,
        isCopy: *mut jboolean,
    ) -> *mut jdouble, // 190
    pub _pad_191_to_196: [*mut c_void; 6],
    pub ReleaseFloatArrayElements:
        unsafe extern "C" fn(env: *mut JNIEnv, array: jfloatArray, elems: *mut jfloat, mode: jint), // 197
    pub ReleaseDoubleArrayElements: unsafe extern "C" fn(
        env: *mut JNIEnv,
        array: jdoubleArray,
        elems: *mut jdouble,
        mode: jint,
    ), // 198
    pub _pad_199_to_212: [*mut c_void; 14],
    pub SetFloatArrayRegion: unsafe extern "C" fn(
        env: *mut JNIEnv,
        array: jfloatArray,
        start: jsize,
        len: jsize,
        buf: *const jfloat,
    ), // 213
    pub SetDoubleArrayRegion: unsafe extern "C" fn(
        env: *mut JNIEnv,
        array: jdoubleArray,
        start: jsize,
        len: jsize,
        buf: *const jdouble,
    ), // 214
}

pub type JNIEnv = *const JNINativeInterface;

unsafe fn jstring_to_rust(env: *mut JNIEnv, s: jstring) -> String {
    if env.is_null() || s.is_null() {
        return String::new();
    }
    let funcs = &**env;
    let len = (funcs.GetStringLength)(env, s);
    let ptr = (funcs.GetStringChars)(env, s, std::ptr::null_mut());
    if ptr.is_null() {
        return String::new();
    }
    let out = String::from_utf16_lossy(std::slice::from_raw_parts(ptr, len as usize));
    (funcs.ReleaseStringChars)(env, s, ptr);
    out
}

unsafe fn rust_to_jstring(env: *mut JNIEnv, s: &str) -> jstring {
    if env.is_null() {
        return std::ptr::null_mut();
    }
    let funcs = &**env;
    let utf16: Vec<u16> = s.encode_utf16().collect();
    (funcs.NewString)(env, utf16.as_ptr(), utf16.len() as jsize)
}

// ============================================================================
// 1. High-Speed Stroke Smoothing (Chaikin + Auto-Straighten) & Hit Testing
// ============================================================================

/// Smooths interleaved `[x0, y0, p0, x1, y1, p1, ...]` points using Chaikin corner-cutting
/// and optionally snaps near-straight strokes to a crisp 2-point geometric line.
pub fn smooth_stroke_points(pts: &[f32], auto_straighten: bool) -> Vec<f32> {
    let n = pts.len() / 3;
    if n < 3 {
        return pts.to_vec();
    }

    if auto_straighten && n >= 6 {
        let x0 = pts[0];
        let y0 = pts[1];
        let p0 = pts[2];
        let x1 = pts[(n - 1) * 3];
        let y1 = pts[(n - 1) * 3 + 1];
        let p1 = pts[(n - 1) * 3 + 2];
        let dx = x1 - x0;
        let dy = y1 - y0;
        let chord = dx.hypot(dy);
        if chord > 45.0 {
            let mut max_dev = 0.0_f32;
            for i in 1..(n - 1) {
                let px = pts[i * 3];
                let py = pts[i * 3 + 1];
                let dist = ((dy * px - dx * py + x1 * y0 - y1 * x0).abs()) / chord;
                if dist > max_dev {
                    max_dev = dist;
                }
            }
            if max_dev <= (chord * 0.042).max(4.5) {
                let avg_p = (p0 + p1) * 0.5;
                return vec![x0, y0, avg_p, x1, y1, avg_p];
            }
        }
    }

    // One-pass Chaikin smoothing preserving exact endpoints
    let mut out = Vec::with_capacity(n * 3 * 2);
    out.push(pts[0]);
    out.push(pts[1]);
    out.push(pts[2]);
    for i in 0..(n - 1) {
        let ax = pts[i * 3];
        let ay = pts[i * 3 + 1];
        let ap = pts[i * 3 + 2];
        let bx = pts[(i + 1) * 3];
        let by = pts[(i + 1) * 3 + 1];
        let bp = pts[(i + 1) * 3 + 2];
        // Q = 0.75*A + 0.25*B, R = 0.25*A + 0.75*B
        out.push(ax * 0.75 + bx * 0.25);
        out.push(ay * 0.75 + by * 0.25);
        out.push(ap * 0.75 + bp * 0.25);
        out.push(ax * 0.25 + bx * 0.75);
        out.push(ay * 0.25 + by * 0.75);
        out.push(ap * 0.25 + bp * 0.75);
    }
    out.push(pts[(n - 1) * 3]);
    out.push(pts[(n - 1) * 3 + 1]);
    out.push(pts[(n - 1) * 3 + 2]);
    out
}

/// Fast point-to-polyline hit test for zero-GC eraser intersection.
pub fn hit_test_polyline(pts: &[f32], ex: f32, ey: f32, radius: f32) -> bool {
    let n = pts.len() / 2;
    if n == 0 {
        return false;
    }
    let r2 = radius * radius;
    if n == 1 {
        let dx = pts[0] - ex;
        let dy = pts[1] - ey;
        return dx * dx + dy * dy <= r2;
    }
    for i in 0..(n - 1) {
        let ax = pts[i * 2];
        let ay = pts[i * 2 + 1];
        let bx = pts[(i + 1) * 2];
        let by = pts[(i + 1) * 2 + 1];
        let abx = bx - ax;
        let aby = by - ay;
        let len2 = abx * abx + aby * aby;
        let t = if len2 < 1e-6 {
            0.0
        } else {
            (((ex - ax) * abx + (ey - ay) * aby) / len2).clamp(0.0, 1.0)
        };
        let cx = ax + t * abx;
        let cy = ay + t * aby;
        let dx = ex - cx;
        let dy = ey - cy;
        if dx * dx + dy * dy <= r2 {
            return true;
        }
    }
    false
}

// ============================================================================
// 2. LaTeX -> GeoGebra Command Converter (Rust Port of latexToGeoGebra.ts)
// ============================================================================

fn convert_latex_expr(src: &str) -> Result<String, String> {
    if src.len() > 8192 || src.matches('{').count() > 128 {
        return Err("LaTeX input too complex".into());
    }
    let chars: Vec<char> = src.chars().collect();
    let mut i = 0usize;

    fn skip_ws(chars: &[char], i: &mut usize) {
        while *i < chars.len() && chars[*i].is_whitespace() {
            *i += 1;
        }
    }

    fn read_group(
        chars: &[char],
        i: &mut usize,
        open: char,
        close: char,
    ) -> Result<String, String> {
        if *i >= chars.len() || chars[*i] != open {
            return Err("missing group".into());
        }
        *i += 1;
        let mut depth = 1usize;
        let start = *i;
        while *i < chars.len() && depth > 0 {
            if chars[*i] == open {
                depth += 1;
            } else if chars[*i] == close {
                depth -= 1;
            }
            *i += 1;
        }
        if depth != 0 {
            return Err("unclosed group".into());
        }
        let inner: String = chars[start..(*i - 1)].iter().collect();
        convert_latex_expr(&inner)
    }

    fn read_arg(chars: &[char], i: &mut usize) -> Result<String, String> {
        skip_ws(chars, i);
        if *i >= chars.len() {
            return Err("missing argument".into());
        }
        if chars[*i] == '{' {
            return read_group(chars, i, '{', '}');
        }
        if chars[*i] == '\\' {
            *i += 1;
            let start = *i;
            while *i < chars.len() && chars[*i].is_ascii_alphabetic() {
                *i += 1;
            }
            let name: String = chars[start..*i].iter().collect();
            return match name.as_str() {
                "sqrt" => Ok(format!("sqrt({})", read_arg(chars, i)?)),
                "pi" => Ok("pi".into()),
                _ => Err(format!("unknown arg \\{}", name)),
            };
        }
        let c = chars[*i];
        *i += 1;
        Ok(c.to_string())
    }

    let mut out = String::new();
    while i < chars.len() {
        let ch = chars[i];
        i += 1;
        if ch == '\\' {
            let start = i;
            while i < chars.len() && chars[i].is_ascii_alphabetic() {
                i += 1;
            }
            if i == start {
                if i < chars.len() {
                    i += 1;
                }
                continue;
            }
            let name: String = chars[start..i].iter().collect();
            match name.as_str() {
                "frac" | "dfrac" | "tfrac" => {
                    let a = read_arg(&chars, &mut i)?;
                    let b = read_arg(&chars, &mut i)?;
                    out.push_str(&format!("(({})/({}))", a, b));
                }
                "sqrt" => {
                    skip_ws(&chars, &mut i);
                    let root_n = if i < chars.len() && chars[i] == '[' {
                        Some(read_group(&chars, &mut i, '[', ']')?)
                    } else {
                        None
                    };
                    let a = read_arg(&chars, &mut i)?;
                    if let Some(n) = root_n {
                        out.push_str(&format!("(({})^(1/({})))", a, n));
                    } else {
                        out.push_str(&format!("sqrt({})", a));
                    }
                }
                "boxed" | "mathrm" | "mathbf" | "text" => {
                    out.push_str(&read_arg(&chars, &mut i)?);
                }
                "displaystyle" | "textstyle" | "left" | "right" | "quad" | "qquad" => {
                    out.push(' ');
                }
                "sin" | "cos" | "tan" | "cot" | "sec" | "csc" | "ln" | "log" | "pi" => {
                    out.push_str(&format!(" {} ", name));
                }
                "arcsin" => out.push_str(" asin "),
                "arccos" => out.push_str(" acos "),
                "arctan" => out.push_str(" atan "),
                "cdot" | "times" => out.push_str(" * "),
                "div" => out.push_str(" / "),
                "pm" => out.push_str(" ± "),
                "mp" => out.push_str(" ∓ "),
                _ => return Err(format!("unknown macro \\{}", name)),
            }
        } else if ch == '{' {
            i -= 1;
            let g = read_group(&chars, &mut i, '{', '}')?;
            out.push_str(&format!("({})", g));
        } else if ch == '}' {
            return Err("unexpected }".into());
        } else {
            out.push(ch);
        }
    }
    Ok(out)
}

fn insert_implicit_mul(input: &str) -> String {
    let mut tokens: Vec<String> = Vec::new();
    let chars: Vec<char> = input.chars().collect();
    let mut i = 0;
    while i < chars.len() {
        let c = chars[i];
        if c.is_whitespace() {
            i += 1;
        } else if c.is_ascii_digit() || c == '.' {
            let s = i;
            while i < chars.len() && (chars[i].is_ascii_digit() || chars[i] == '.') {
                i += 1;
            }
            tokens.push(chars[s..i].iter().collect());
        } else if c.is_ascii_alphabetic() {
            let s = i;
            while i < chars.len() && chars[i].is_ascii_alphabetic() {
                i += 1;
            }
            tokens.push(chars[s..i].iter().collect());
        } else {
            tokens.push(c.to_string());
            i += 1;
        }
    }

    let is_func = |t: &str| {
        matches!(
            t,
            "f" | "g"
                | "sin"
                | "cos"
                | "tan"
                | "cot"
                | "sec"
                | "csc"
                | "sqrt"
                | "abs"
                | "exp"
                | "ln"
                | "log"
                | "cbrt"
                | "asin"
                | "acos"
                | "atan"
        )
    };
    let is_num_or_ident = |t: &str| {
        t.chars()
            .next()
            .map(|c| c.is_ascii_alphanumeric() || c == '.')
            .unwrap_or(false)
    };

    let mut res = String::new();
    for j in 0..tokens.len() {
        let t = &tokens[j];
        if j > 0 {
            let prev = &tokens[j - 1];
            let prev_ends_val = is_num_or_ident(prev) || prev == ")";
            let cur_starts_val = t
                .chars()
                .next()
                .map(|c| c.is_ascii_alphabetic() || c == '(')
                .unwrap_or(false);
            if prev_ends_val && cur_starts_val && !(t == "(" && is_func(prev)) {
                res.push('*');
            }
        }
        res.push_str(t);
    }
    res
}

/// Converts LaTeX string to newline-separated GeoGebra commands.
pub fn latex_to_geogebra_commands(raw_latex: &str) -> Result<Vec<String>, String> {
    let cleaned = raw_latex
        .trim()
        .trim_matches(|c| matches!(c, '。' | '，' | ',' | ';' | '.'))
        .replace('$', "")
        .replace('~', " ")
        .replace('−', "-")
        .replace('×', "*")
        .replace('÷', "/")
        .replace('²', "^2")
        .replace('³', "^3");

    let converted = convert_latex_expr(&cleaned)?;
    let variants: Vec<String> = if converted.contains('±') || converted.contains('∓') {
        vec![
            converted.replace('±', "+").replace('∓', "-"),
            converted.replace('±', "-").replace('∓', "+"),
        ]
    } else {
        vec![converted]
    };

    let mut commands = Vec::new();
    for v in variants {
        let expr = insert_implicit_mul(&v);
        if expr.is_empty() {
            return Err("empty expression".into());
        }
        if !expr.contains('=') {
            commands.push(format!("f(x)={}", expr));
        } else {
            let parts: Vec<&str> = expr.split('=').collect();
            if parts.len() != 2 || parts[0].is_empty() || parts[1].is_empty() {
                return Err("invalid equation".into());
            }
            let (lhs, rhs) = (parts[0], parts[1]);
            if lhs == "y" || lhs == "f(x)" || lhs == "x" || expr.contains('y') {
                commands.push(expr);
            } else if rhs == "0" {
                commands.push(format!("f(x)={}", lhs));
            } else {
                commands.push(format!("f(x)=({})-({})", lhs, rhs));
            }
        }
    }
    Ok(commands)
}

// ============================================================================
// 3. Fast Pure Rust Symbolic Calculus & Function Evaluator (Zero-GC)
// ============================================================================

#[derive(Clone, Debug)]
pub enum Expr {
    Num(f64),
    Var(String),
    Neg(Box<Expr>),
    Bin(char, Box<Expr>, Box<Expr>),
    Call(String, Box<Expr>),
}

#[derive(Clone, Debug, PartialEq)]
enum Tok {
    Num(f64),
    Ident(String),
    Op(char),
    LParen,
    RParen,
}

fn tokenize_math(raw: &str) -> Result<Vec<Tok>, String> {
    let s = raw
        .to_ascii_lowercase()
        .replace('·', "*")
        .replace('（', "(")
        .replace('）', ")")
        .replace('√', "sqrt")
        .replace('−', "-")
        .replace('×', "*")
        .replace('÷', "/")
        .replace('π', " pi ")
        .replace('²', "^2")
        .replace('³', "^3");
    let chars: Vec<char> = s.chars().collect();
    let mut raw_toks = Vec::new();
    let mut i = 0;
    while i < chars.len() {
        let c = chars[i];
        if c.is_whitespace() {
            i += 1;
        } else if c.is_ascii_digit() || c == '.' {
            let start = i;
            while i < chars.len() && (chars[i].is_ascii_digit() || chars[i] == '.') {
                i += 1;
            }
            if chars.get(i) == Some(&'e') {
                let j = i + 1 + usize::from(matches!(chars.get(i + 1), Some('+' | '-')));
                if chars.get(j).is_some_and(char::is_ascii_digit) {
                    i = j;
                    while i < chars.len() && chars[i].is_ascii_digit() {
                        i += 1;
                    }
                }
            }
            let num: f64 = chars[start..i]
                .iter()
                .collect::<String>()
                .parse()
                .map_err(|_| "数字格式错误".to_string())?;
            if !num.is_finite() {
                return Err("数字超出范围".into());
            }
            raw_toks.push(Tok::Num(num));
        } else if c.is_ascii_alphabetic() {
            let start = i;
            while i < chars.len() && chars[i].is_ascii_alphabetic() {
                i += 1;
            }
            let ident: String = chars[start..i].iter().collect();
            raw_toks.push(Tok::Ident(ident));
        } else if matches!(c, '+' | '-' | '*' | '/' | '^') {
            raw_toks.push(Tok::Op(c));
            i += 1;
        } else if c == '(' {
            raw_toks.push(Tok::LParen);
            i += 1;
        } else if c == ')' {
            raw_toks.push(Tok::RParen);
            i += 1;
        } else {
            return Err(format!("无法识别字符 '{}'", c));
        }
    }

    // Insert implicit multiplication
    let mut out = Vec::with_capacity(raw_toks.len() * 2);
    for t in raw_toks {
        if let Some(prev) = out.last() {
            let prev_val = matches!(prev, Tok::Num(_) | Tok::Ident(_) | Tok::RParen);
            let cur_val = matches!(t, Tok::Ident(_) | Tok::LParen | Tok::Num(_));
            let is_fn_call = matches!(prev, Tok::Ident(id) if !matches!(id.as_str(),"x"|"e"|"pi"))
                && matches!(t, Tok::LParen);
            if matches!(prev, Tok::Num(_)) && matches!(t, Tok::Num(_)) {
                return Err("数字之间缺少运算符".into());
            }
            if prev_val && cur_val && !is_fn_call {
                out.push(Tok::Op('*'));
            }
        }
        out.push(t);
    }
    Ok(out)
}

struct MathParser {
    toks: Vec<Tok>,
    pos: usize,
}

impl MathParser {
    fn peek(&self) -> Option<&Tok> {
        self.toks.get(self.pos)
    }
    fn next(&mut self) -> Option<Tok> {
        if self.pos < self.toks.len() {
            let t = self.toks[self.pos].clone();
            self.pos += 1;
            Some(t)
        } else {
            None
        }
    }
    fn parse_add(&mut self) -> Result<Expr, String> {
        let mut lhs = self.parse_mul()?;
        while let Some(Tok::Op(op @ ('+' | '-'))) = self.peek().cloned() {
            self.next();
            let rhs = self.parse_mul()?;
            lhs = Expr::Bin(op, Box::new(lhs), Box::new(rhs));
        }
        Ok(lhs)
    }
    fn parse_mul(&mut self) -> Result<Expr, String> {
        let mut lhs = self.parse_unary()?;
        while let Some(Tok::Op(op @ ('*' | '/'))) = self.peek().cloned() {
            self.next();
            let rhs = self.parse_unary()?;
            lhs = Expr::Bin(op, Box::new(lhs), Box::new(rhs));
        }
        Ok(lhs)
    }
    fn parse_unary(&mut self) -> Result<Expr, String> {
        if let Some(Tok::Op('-')) = self.peek() {
            self.next();
            return Ok(Expr::Neg(Box::new(self.parse_unary()?)));
        }
        if let Some(Tok::Op('+')) = self.peek() {
            self.next();
            return self.parse_unary();
        }
        self.parse_pow()
    }
    fn parse_pow(&mut self) -> Result<Expr, String> {
        let base = self.parse_primary()?;
        if let Some(Tok::Op('^')) = self.peek() {
            self.next();
            let exp = self.parse_unary()?;
            return Ok(Expr::Bin('^', Box::new(base), Box::new(exp)));
        }
        Ok(base)
    }
    fn parse_primary(&mut self) -> Result<Expr, String> {
        match self.next() {
            Some(Tok::Num(v)) => Ok(Expr::Num(v)),
            Some(Tok::Ident(name)) => {
                if let Some(Tok::LParen) = self.peek() {
                    self.next();
                    let arg = self.parse_add()?;
                    if self.next() != Some(Tok::RParen) {
                        return Err("缺少右括号".into());
                    }
                    if !matches!(
                        name.as_str(),
                        "sin"
                            | "cos"
                            | "tan"
                            | "asin"
                            | "acos"
                            | "atan"
                            | "exp"
                            | "ln"
                            | "log"
                            | "sqrt"
                            | "abs"
                            | "sinh"
                            | "cosh"
                            | "tanh"
                    ) {
                        return Err(format!("不支持的函数 {name}"));
                    }
                    Ok(Expr::Call(name, Box::new(arg)))
                } else {
                    if !matches!(name.as_str(), "x" | "pi" | "e") {
                        return Err(format!("未知变量 {name}，函数需要括号"));
                    }
                    Ok(Expr::Var(name))
                }
            }
            Some(Tok::LParen) => {
                let inner = self.parse_add()?;
                if self.next() != Some(Tok::RParen) {
                    return Err("缺少右括号".into());
                }
                Ok(inner)
            }
            _ => Err("请检查运算符和括号".into()),
        }
    }
}

pub fn parse_math(raw: &str) -> Result<Expr, String> {
    if raw.len() > 1024 {
        return Err("表达式过长".into());
    }
    // Older graph cards stored y= / f(x)= and LaTeX-style function names.
    let input = raw.trim().replace('\\', "");
    let input = input
        .strip_prefix("y=")
        .or_else(|| input.strip_prefix("f(x)="))
        .unwrap_or(&input);
    let toks = tokenize_math(input)?;
    if toks.len() > 192 {
        return Err("表达式过于复杂，请分段输入".into());
    }
    let mut p = MathParser { toks, pos: 0 };
    let e = p.parse_add()?;
    if p.pos != p.toks.len() {
        return Err("表达式末尾有多余字符".into());
    }
    Ok(e)
}

pub fn eval_math(e: &Expr, x: f64) -> f64 {
    match e {
        Expr::Num(v) => *v,
        Expr::Var(name) => match name.as_str() {
            "x" => x,
            "pi" => std::f64::consts::PI,
            "e" => std::f64::consts::E,
            _ => f64::NAN,
        },
        Expr::Neg(inner) => -eval_math(inner, x),
        Expr::Bin(op, l, r) => {
            let a = eval_math(l, x);
            let b = eval_math(r, x);
            if !a.is_finite() || !b.is_finite() {
                return f64::NAN;
            }
            match op {
                '+' => a + b,
                '-' => a - b,
                '*' => a * b,
                '/' => a / b,
                '^' => a.powf(b),
                _ => f64::NAN,
            }
        }
        Expr::Call(fn_name, arg) => {
            let v = eval_math(arg, x);
            if !v.is_finite() {
                return f64::NAN;
            }
            match fn_name.as_str() {
                "sinh" => v.sinh(),
                "cosh" => v.cosh(),
                "tanh" => v.tanh(),
                "tan" if v.cos().abs() < 1e-14 => f64::NAN,
                "sin" => v.sin(),
                "cos" => v.cos(),
                "tan" => v.tan(),
                "asin" => v.asin(),
                "acos" => v.acos(),
                "atan" => v.atan(),
                "sqrt" => v.sqrt(),
                "abs" => v.abs(),
                "ln" => v.ln(),
                "log" => v.log10(),
                "exp" => v.exp(),
                _ => f64::NAN,
            }
        }
    }
}

fn diff_raw(e: &Expr, v: &str) -> Expr {
    match e {
        Expr::Num(_) => Expr::Num(0.0),
        Expr::Var(name) => Expr::Num(if name.eq_ignore_ascii_case(v) {
            1.0
        } else {
            0.0
        }),
        Expr::Neg(inner) => Expr::Neg(Box::new(diff_raw(inner, v))),
        Expr::Bin(op, l, r) => match op {
            '+' => Expr::Bin('+', Box::new(diff_raw(l, v)), Box::new(diff_raw(r, v))),
            '-' => Expr::Bin('-', Box::new(diff_raw(l, v)), Box::new(diff_raw(r, v))),
            '*' => Expr::Bin(
                '+',
                Box::new(Expr::Bin('*', Box::new(diff_raw(l, v)), r.clone())),
                Box::new(Expr::Bin('*', l.clone(), Box::new(diff_raw(r, v)))),
            ),
            '/' => Expr::Bin(
                '/',
                Box::new(Expr::Bin(
                    '-',
                    Box::new(Expr::Bin('*', Box::new(diff_raw(l, v)), r.clone())),
                    Box::new(Expr::Bin('*', l.clone(), Box::new(diff_raw(r, v)))),
                )),
                Box::new(Expr::Bin('^', r.clone(), Box::new(Expr::Num(2.0)))),
            ),
            '^' => {
                if let Expr::Num(n) = simplify_math(r) {
                    Expr::Bin(
                        '*',
                        Box::new(Expr::Bin(
                            '*',
                            Box::new(Expr::Num(n)),
                            Box::new(Expr::Bin('^', l.clone(), Box::new(Expr::Num(n - 1.0)))),
                        )),
                        Box::new(diff_raw(l, v)),
                    )
                } else {
                    Expr::Bin(
                        '*',
                        Box::new(e.clone()),
                        Box::new(Expr::Bin(
                            '+',
                            Box::new(Expr::Bin(
                                '*',
                                Box::new(diff_raw(r, v)),
                                Box::new(Expr::Call("ln".into(), l.clone())),
                            )),
                            Box::new(Expr::Bin(
                                '/',
                                Box::new(Expr::Bin('*', r.clone(), Box::new(diff_raw(l, v)))),
                                l.clone(),
                            )),
                        )),
                    )
                }
            }
            _ => Expr::Num(0.0),
        },
        Expr::Call(f, arg) => {
            let du = diff_raw(arg, v);
            let outer = match f.to_ascii_lowercase().as_str() {
                "asin" | "acos" | "atan" | "log" | "abs" | "sinh" | "cosh" | "tanh" => {
                    outer_derivative(f, arg)
                }
                "sin" => Expr::Call("cos".into(), arg.clone()),
                "cos" => Expr::Neg(Box::new(Expr::Call("sin".into(), arg.clone()))),
                "tan" => Expr::Bin(
                    '/',
                    Box::new(Expr::Num(1.0)),
                    Box::new(Expr::Bin(
                        '^',
                        Box::new(Expr::Call("cos".into(), arg.clone())),
                        Box::new(Expr::Num(2.0)),
                    )),
                ),
                "exp" => Expr::Call("exp".into(), arg.clone()),
                "ln" => Expr::Bin('/', Box::new(Expr::Num(1.0)), arg.clone()),
                "sqrt" => Expr::Bin(
                    '/',
                    Box::new(Expr::Num(1.0)),
                    Box::new(Expr::Bin(
                        '*',
                        Box::new(Expr::Num(2.0)),
                        Box::new(Expr::Call("sqrt".into(), arg.clone())),
                    )),
                ),
                _ => Expr::Num(0.0),
            };
            Expr::Bin('*', Box::new(outer), Box::new(du))
        }
    }
}

pub fn simplify_math(e: &Expr) -> Expr {
    match e {
        Expr::Num(_) | Expr::Var(_) => e.clone(),
        Expr::Neg(inner) => match simplify_math(inner) {
            Expr::Num(v) => Expr::Num(-v),
            Expr::Neg(x) => *x,
            other => Expr::Neg(Box::new(other)),
        },
        Expr::Call(f, arg) => Expr::Call(f.clone(), Box::new(simplify_math(arg))),
        Expr::Bin(op, l, r) => {
            let sl = simplify_math(l);
            let sr = simplify_math(r);
            if let (Expr::Num(a), Expr::Num(b)) = (&sl, &sr) {
                let res = eval_math(
                    &Expr::Bin(*op, Box::new(Expr::Num(*a)), Box::new(Expr::Num(*b))),
                    0.0,
                );
                if res.is_finite() {
                    return Expr::Num(res);
                }
            }
            match op {
                '+' => match (&sl, &sr) {
                    (Expr::Num(v), _) if *v == 0.0 => sr,
                    (_, Expr::Num(v)) if *v == 0.0 => sl,
                    _ => Expr::Bin('+', Box::new(sl), Box::new(sr)),
                },
                '-' => match (&sl, &sr) {
                    (_, Expr::Num(v)) if *v == 0.0 => sl,
                    (Expr::Num(v), _) if *v == 0.0 => simplify_math(&Expr::Neg(Box::new(sr))),
                    _ => Expr::Bin('-', Box::new(sl), Box::new(sr)),
                },
                '*' => match (&sl, &sr) {
                    (Expr::Num(v), _) if *v == 0.0 => Expr::Num(0.0),
                    (_, Expr::Num(v)) if *v == 0.0 => Expr::Num(0.0),
                    (Expr::Num(v), _) if *v == 1.0 => sr,
                    (_, Expr::Num(v)) if *v == 1.0 => sl,
                    _ => Expr::Bin('*', Box::new(sl), Box::new(sr)),
                },
                '/' => match (&sl, &sr) {
                    (Expr::Num(v), _) if *v == 0.0 => Expr::Num(0.0),
                    (_, Expr::Num(v)) if *v == 1.0 => sl,
                    _ => Expr::Bin('/', Box::new(sl), Box::new(sr)),
                },
                '^' => match (&sl, &sr) {
                    (_, Expr::Num(v)) if *v == 0.0 => Expr::Num(1.0),
                    (_, Expr::Num(v)) if *v == 1.0 => sl,
                    _ => Expr::Bin('^', Box::new(sl), Box::new(sr)),
                },
                _ => Expr::Bin(*op, Box::new(sl), Box::new(sr)),
            }
        }
    }
}

pub fn format_num(v: f64) -> String {
    if v == 0.0 {
        "0".into()
    } else {
        v.to_string()
    }
}

pub fn format_expr(e: &Expr) -> String {
    match e {
        Expr::Num(v) => format_num(*v),
        Expr::Var(name) => name.clone(),
        Expr::Neg(inner) => format!("-{}", wrap_bin(inner)),
        Expr::Call(f, arg) => format!("{}({})", f, format_expr(arg)),
        Expr::Bin(op, l, r) => match op {
            '+' => format!("{} + {}", format_expr(l), format_expr(r)),
            '-' => format!("{} - {}", format_expr(l), wrap_add_sub(r)),
            '*' => format!("{}*{}", wrap_add_sub(l), wrap_add_sub(r)),
            '/' => format!("{}/{}", wrap_add_sub(l), wrap_bin(r)),
            '^' => format!("{}^{}", wrap_bin(l), wrap_bin(r)),
            _ => format!("{}{}{}", format_expr(l), op, format_expr(r)),
        },
    }
}

fn wrap_add_sub(e: &Expr) -> String {
    if matches!(e, Expr::Bin('+' | '-', _, _)) {
        format!("({})", format_expr(e))
    } else {
        format_expr(e)
    }
}

fn wrap_bin(e: &Expr) -> String {
    if matches!(e, Expr::Bin(_, _, _) | Expr::Neg(_)) || matches!(e,Expr::Num(n) if *n < 0.0) {
        format!("({})", format_expr(e))
    } else {
        format_expr(e)
    }
}

pub fn simpson_integral(expr: &Expr, a: f64, b: f64, n: usize) -> f64 {
    let steps = if n % 2 == 0 { n.max(2) } else { n + 1 };
    let h = (b - a) / (steps as f64);
    let mut sum = eval_math(expr, a) + eval_math(expr, b);
    for i in 1..steps {
        let x = a + (i as f64) * h;
        let y = eval_math(expr, x);
        if !y.is_finite() {
            return f64::NAN;
        }
        sum += (if i % 2 == 0 { 2.0 } else { 4.0 }) * y;
    }
    sum * h / 3.0
}

pub fn solve_roots_str(raw: &str) -> Result<Vec<f64>, String> {
    let parts: Vec<&str> = raw.split('=').collect();
    let expr = if parts.len() == 2 {
        Expr::Bin(
            '-',
            Box::new(parse_math(parts[0])?),
            Box::new(parse_math(parts[1])?),
        )
    } else {
        parse_math(raw)?
    };
    roots_in(&expr, -50., 50.)
}

// ============================================================================
// 4. Exported JNI Entry Points for com.mathboard.nativeapp.rust.RustMathCore
// ============================================================================

fn ffi_guard<T>(fallback: impl FnOnce() -> T, work: impl FnOnce() -> T) -> T {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(work)).unwrap_or_else(|_| fallback())
}

unsafe fn empty_float_array(env: *mut JNIEnv) -> jfloatArray {
    if env.is_null() { return std::ptr::null_mut(); }
    ((**env).NewFloatArray)(env, 0)
}

unsafe fn empty_double_array(env: *mut JNIEnv) -> jdoubleArray {
    if env.is_null() { return std::ptr::null_mut(); }
    ((**env).NewDoubleArray)(env, 0)
}

#[no_mangle]
pub unsafe extern "C" fn Java_com_mathboard_nativeapp_rust_RustMathCore_nativeEngineInfo(
    env: *mut JNIEnv,
    _cls: jclass,
) -> jstring {
    ffi_guard(|| rust_to_jstring(env, ""), || {
        rust_to_jstring(env, "Rust 3.1 · ARM64")
    })
}

#[no_mangle]
pub unsafe extern "C" fn Java_com_mathboard_nativeapp_rust_RustMathCore_nativeSmoothStroke(
    env: *mut JNIEnv,
    _cls: jclass,
    points: jfloatArray,
    auto_straighten: jboolean,
) -> jfloatArray {
    ffi_guard(|| empty_float_array(env), || {
        if env.is_null() || points.is_null() {
            return std::ptr::null_mut();
        }
        let funcs = &**env;
        let len = (funcs.GetArrayLength)(env, points) as usize;
        let ptr = (funcs.GetFloatArrayElements)(env, points, std::ptr::null_mut());
        if ptr.is_null() {
            return std::ptr::null_mut();
        }
        let slice = std::slice::from_raw_parts(ptr, len);
        let smoothed = smooth_stroke_points(slice, auto_straighten != 0);
        (funcs.ReleaseFloatArrayElements)(env, points, ptr, 2); // JNI_ABORT

        let out_arr = (funcs.NewFloatArray)(env, smoothed.len() as jsize);
        if !out_arr.is_null() && !smoothed.is_empty() {
            (funcs.SetFloatArrayRegion)(env, out_arr, 0, smoothed.len() as jsize, smoothed.as_ptr());
        }
        out_arr
    })
}

#[no_mangle]
pub unsafe extern "C" fn Java_com_mathboard_nativeapp_rust_RustMathCore_nativeHitTestStroke(
    env: *mut JNIEnv,
    _cls: jclass,
    xy_points: jfloatArray,
    ex: jfloat,
    ey: jfloat,
    radius: jfloat,
) -> jboolean {
    ffi_guard(|| 0, || {
        if env.is_null() || xy_points.is_null() {
            return 0;
        }
        let funcs = &**env;
        let len = (funcs.GetArrayLength)(env, xy_points) as usize;
        let ptr = (funcs.GetFloatArrayElements)(env, xy_points, std::ptr::null_mut());
        if ptr.is_null() {
            return 0;
        }
        let slice = std::slice::from_raw_parts(ptr, len);
        let hit = hit_test_polyline(slice, ex, ey, radius);
        (funcs.ReleaseFloatArrayElements)(env, xy_points, ptr, 2);
        if hit {
            1
        } else {
            0
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn Java_com_mathboard_nativeapp_rust_RustMathCore_nativeLatexToGeoGebra(
    env: *mut JNIEnv,
    _cls: jclass,
    latex: jstring,
) -> jstring {
    ffi_guard(|| rust_to_jstring(env, ""), || {
        let raw = jstring_to_rust(env, latex);
        match latex_to_geogebra_commands(&raw) {
            Ok(cmds) => rust_to_jstring(env, &cmds.join("\n")),
            Err(e) => rust_to_jstring(env, &format!("ERR:{}", e)),
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn Java_com_mathboard_nativeapp_rust_RustMathCore_nativeCalculate(
    env: *mut JNIEnv,
    _cls: jclass,
    expr: jstring,
    op: jint,
    a: jdouble,
    b: jdouble,
) -> jstring {
    ffi_guard(|| rust_to_jstring(env, ""), || {
        let raw = jstring_to_rust(env, expr);
        let result = calculate(&raw, op, a, b).unwrap_or_else(|err| format!("ERR:{err}"));
        rust_to_jstring(env, &result)
    })
}

#[no_mangle]
pub unsafe extern "C" fn Java_com_mathboard_nativeapp_rust_RustMathCore_nativeDerivative(
    env: *mut JNIEnv,
    _cls: jclass,
    expr: jstring,
) -> jstring {
    ffi_guard(|| rust_to_jstring(env, ""), || {
        let raw = jstring_to_rust(env, expr);
        match parse_math(&raw) {
            Ok(ast) => {
                let d = simplify_math(&diff_raw(&ast, "x"));
                rust_to_jstring(env, &format_expr(&d))
            }
            Err(e) => rust_to_jstring(env, &format!("ERR:{}", e)),
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn Java_com_mathboard_nativeapp_rust_RustMathCore_nativeDefiniteIntegral(
    env: *mut JNIEnv,
    _cls: jclass,
    expr: jstring,
    a: jdouble,
    b: jdouble,
) -> jdouble {
    ffi_guard(|| f64::NAN, || {
        let raw = jstring_to_rust(env, expr);
        match parse_math(&raw) {
            Ok(ast) => integrate(&ast, a, b),
            Err(_) => f64::NAN,
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn Java_com_mathboard_nativeapp_rust_RustMathCore_nativeSolveRoots(
    env: *mut JNIEnv,
    _cls: jclass,
    equation: jstring,
) -> jstring {
    ffi_guard(|| rust_to_jstring(env, ""), || {
        let raw = jstring_to_rust(env, equation);
        match solve_roots_str(&raw) {
            Ok(roots) => {
                let joined = roots
                    .into_iter()
                    .map(format_num)
                    .collect::<Vec<_>>()
                    .join(", ");
                rust_to_jstring(env, &joined)
            }
            Err(e) => rust_to_jstring(env, &format!("ERR:{}", e)),
        }
    })
}

#[no_mangle]
pub unsafe extern "C" fn Java_com_mathboard_nativeapp_rust_RustMathCore_nativeSampleCurve(
    env: *mut JNIEnv,
    _cls: jclass,
    expr: jstring,
    x_min: jdouble,
    x_max: jdouble,
    samples: jint,
) -> jdoubleArray {
    ffi_guard(|| empty_double_array(env), || {
        if env.is_null() || !(2..=16385).contains(&samples) {
            return std::ptr::null_mut();
        }
        let funcs = &**env;
        let raw = jstring_to_rust(env, expr);
        let ast = match parse_math(&raw) {
            Ok(a) => a,
            Err(_) => return std::ptr::null_mut(),
        };
        let n = samples as usize;
        let mut ys = Vec::with_capacity(n);
        for i in 0..n {
            let x = x_min + (x_max - x_min) * (i as f64) / ((n - 1) as f64);
            ys.push(eval_math(&ast, x));
        }
        let out_arr = (funcs.NewDoubleArray)(env, n as jsize);
        if !out_arr.is_null() {
            (funcs.SetDoubleArrayRegion)(env, out_arr, 0, n as jsize, ys.as_ptr());
        }
        out_arr
    })
}

// ============================================================================
// 5. Rust Unit Tests (`cargo test`)
// ============================================================================

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn panic_and_input_limits() {
        assert_eq!(ffi_guard(|| 42, || panic!("guard")), 42);
        assert!(parse_math(&"(".repeat(50000)).is_err());
        assert!(parse_math(&"1+".repeat(20000)).is_err());
        assert!(convert_latex_expr(&"{".repeat(2000)).is_err());
        for bad in [f64::NAN, f64::INFINITY, f64::NEG_INFINITY] {
            assert!(!eval_math(&parse_math("x+1").unwrap(), bad).is_finite());
        }
    }

    #[test]
    fn test_smooth_and_auto_straighten() {
        // Nearly straight horizontal line -> snaps to 2 endpoints
        let pts = vec![
            0.0, 10.0, 0.5, 20.0, 10.5, 0.5, 40.0, 9.8, 0.5, 60.0, 10.2, 0.5, 80.0, 10.0, 0.5,
            100.0, 10.0, 0.5,
        ];
        let out = smooth_stroke_points(&pts, true);
        assert_eq!(out.len(), 6);
        assert!((out[0] - 0.0).abs() < 1e-4);
        assert!((out[3] - 100.0).abs() < 1e-4);
    }

    #[test]
    fn test_latex_to_geogebra() {
        let cmds = latex_to_geogebra_commands(r"\frac{1}{2}x^2 - \sin(x)").unwrap();
        assert_eq!(cmds.len(), 1);
        assert!(cmds[0].starts_with("f(x)="));
        assert!(cmds[0].contains("sin(x)"));
    }

    #[test]
    fn test_rust_calculus_and_roots() {
        let ast = parse_math("x^3 + 2x").unwrap();
        let d = simplify_math(&diff_raw(&ast, "x"));
        assert!((eval_math(&d, 2.0) - 14.0).abs() < 1e-6);

        let sq = parse_math("x^2").unwrap();
        assert!((simpson_integral(&sq, 0.0, 3.0, 400) - 9.0).abs() < 1e-5);

        let roots = solve_roots_str("x^2 - 9 = 0").unwrap();
        assert_eq!(roots.len(), 2);
        assert!((roots[0] + 3.0).abs() < 1e-4);
        assert!((roots[1] - 3.0).abs() < 1e-4);
    }

    #[test]
    fn test_eraser_hit_test() {
        let poly = vec![0.0, 0.0, 100.0, 0.0];
        assert!(hit_test_polyline(&poly, 50.0, 4.0, 6.0));
        assert!(!hit_test_polyline(&poly, 50.0, 20.0, 6.0));
    }
}

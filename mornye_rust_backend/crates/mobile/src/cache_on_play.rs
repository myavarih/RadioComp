//! Rust Cache-on-Play engine for Levyra + Mornye.
//!
//! Resolves a track via installed Mornye extensions into a bounded LRU cache
//! directory on disk, returning the local audio file path for immediate playback
//! in Media3 / ExoPlayer without needing a VPN when extensions work directly.

use crate::manager::ExtensionManager;
use serde_json::Value;
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Condvar, Mutex};
use std::time::SystemTime;

const AUDIO_EXTENSIONS: &[&str] = &["flac", "m4a", "mp3", "opus", "ogg", "wav", "aac", "alac"];
const DEFAULT_MAX_BYTES: u64 = 1024 * 1024 * 1024; // 1 GiB

#[derive(Debug, thiserror::Error)]
#[cfg_attr(feature = "uniffi", derive(uniffi::Error))]
#[cfg_attr(feature = "uniffi", uniffi(flat_error))]
pub enum CacheOnPlayError {
    #[error("{0}")]
    Operation(String),
}

#[derive(Debug, Clone)]
#[cfg_attr(feature = "uniffi", derive(uniffi::Record))]
pub struct CacheOnPlayResult {
    pub success: bool,
    pub file_path: String,
    pub cache_hit: bool,
    pub provider: String,
    pub audio_codec: String,
    pub bit_depth: u32,
    pub sample_rate: u32,
    pub error: String,
}

#[derive(Debug, Clone)]
#[cfg_attr(feature = "uniffi", derive(uniffi::Record))]
pub struct CacheOnPlayStats {
    pub total_bytes: u64,
    pub file_count: u64,
    pub max_bytes: u64,
}

#[derive(Default)]
struct InFlightState {
    active: HashMap<String, Option<CacheOnPlayResult>>,
}

/// Manages bounded LRU audio caching for Cache-on-Play playback powered by
/// Mornye's Rust extension backend.
#[cfg_attr(feature = "uniffi", derive(uniffi::Object))]
pub struct CacheOnPlayEngine {
    manager: Arc<ExtensionManager>,
    cache_dir: PathBuf,
    max_bytes: AtomicU64,
    in_flight: Mutex<InFlightState>,
    in_flight_cv: Condvar,
}

#[cfg_attr(feature = "uniffi", uniffi::export)]
impl CacheOnPlayEngine {
    #[cfg_attr(feature = "uniffi", uniffi::constructor)]
    pub fn new(
        manager: Arc<ExtensionManager>,
        cache_directory: String,
        max_bytes: u64,
    ) -> Result<Self, CacheOnPlayError> {
        let cache_dir = PathBuf::from(&cache_directory);
        fs::create_dir_all(&cache_dir)
            .map_err(|e| CacheOnPlayError::Operation(format!("create cache dir: {e}")))?;
        let effective_max = if max_bytes == 0 {
            DEFAULT_MAX_BYTES
        } else {
            max_bytes
        };
        Ok(Self {
            manager,
            cache_dir,
            max_bytes: AtomicU64::new(effective_max),
            in_flight: Mutex::new(InFlightState::default()),
            in_flight_cv: Condvar::new(),
        })
    }

    pub fn set_max_bytes(&self, max_bytes: u64) {
        let effective = if max_bytes == 0 {
            DEFAULT_MAX_BYTES
        } else {
            max_bytes
        };
        self.max_bytes.store(effective, Ordering::Relaxed);
        let _ = evict_lru(&self.cache_dir, effective, None);
    }

    pub fn stats(&self) -> CacheOnPlayStats {
        let (total_bytes, file_count) = compute_cache_stats(&self.cache_dir);
        CacheOnPlayStats {
            total_bytes,
            file_count,
            max_bytes: self.max_bytes.load(Ordering::Relaxed),
        }
    }

    pub fn clear_cache(&self) -> Result<u64, CacheOnPlayError> {
        clear_cache_dir(&self.cache_dir)
    }

    pub fn lookup_cached(&self, track_key: String) -> Option<String> {
        let key_hash = hash_key(&track_key);
        find_cached_file(&self.cache_dir, &key_hash).map(|p| {
            touch_file(&p);
            p.to_string_lossy().into_owned()
        })
    }

    /// Resolves a track from cache or downloads it via Mornye's extension
    /// strategy into the bounded LRU cache directory.
    pub fn resolve_or_download(
        &self,
        track_key: String,
        request_json: String,
    ) -> Result<CacheOnPlayResult, CacheOnPlayError> {
        let key_hash = hash_key(&track_key);

        // Fast path: check existing cached audio file.
        if let Some(existing) = find_cached_file(&self.cache_dir, &key_hash) {
            touch_file(&existing);
            return Ok(CacheOnPlayResult {
                success: true,
                file_path: existing.to_string_lossy().into_owned(),
                cache_hit: true,
                provider: "mornye_cache".into(),
                audio_codec: existing
                    .extension()
                    .and_then(|e| e.to_str())
                    .unwrap_or("")
                    .to_uppercase(),
                bit_depth: 0,
                sample_rate: 0,
                error: String::new(),
            });
        }

        // Deduplicate concurrent calls for the same track_key.
        {
            let mut guard = self
                .in_flight
                .lock()
                .map_err(|_| CacheOnPlayError::Operation("in-flight lock poisoned".into()))?;
            loop {
                if let Some(slot) = guard.active.get(&key_hash) {
                    if let Some(done) = slot {
                        return Ok(done.clone());
                    }
                    guard = self.in_flight_cv.wait(guard).map_err(|_| {
                        CacheOnPlayError::Operation("in-flight condvar poisoned".into())
                    })?;
                    // Re-check disk after waiter wakes up.
                    if let Some(existing) = find_cached_file(&self.cache_dir, &key_hash) {
                        touch_file(&existing);
                        return Ok(CacheOnPlayResult {
                            success: true,
                            file_path: existing.to_string_lossy().into_owned(),
                            cache_hit: true,
                            provider: "mornye_cache".into(),
                            audio_codec: existing
                                .extension()
                                .and_then(|e| e.to_str())
                                .unwrap_or("")
                                .to_uppercase(),
                            bit_depth: 0,
                            sample_rate: 0,
                            error: String::new(),
                        });
                    }
                } else {
                    guard.active.insert(key_hash.clone(), None);
                    break;
                }
            }
        }

        let outcome = self.perform_download(&key_hash, &request_json);

        // Publish result and wake any waiters.
        if let Ok(mut guard) = self.in_flight.lock() {
            if let Ok(ref res) = outcome {
                guard.active.insert(key_hash.clone(), Some(res.clone()));
            }
            guard.active.remove(&key_hash);
            self.in_flight_cv.notify_all();
        }

        outcome
    }
}

impl CacheOnPlayEngine {
    fn perform_download(
        &self,
        key_hash: &str,
        request_json: &str,
    ) -> Result<CacheOnPlayResult, CacheOnPlayError> {
        fs::create_dir_all(&self.cache_dir)
            .map_err(|e| CacheOnPlayError::Operation(format!("create cache dir: {e}")))?;

        let mut payload: Value = serde_json::from_str(request_json)
            .map_err(|e| CacheOnPlayError::Operation(format!("invalid request json: {e}")))?;
        let obj = payload
            .as_object_mut()
            .ok_or_else(|| CacheOnPlayError::Operation("request must be a JSON object".into()))?;

        let cache_dir_str = self.cache_dir.to_string_lossy().into_owned();
        obj.insert("output_dir".into(), Value::String(cache_dir_str));
        obj.insert("filename_format".into(), Value::String(key_hash.to_string()));
        obj.insert("use_extensions".into(), Value::Bool(true));
        obj.insert("use_fallback".into(), Value::Bool(true));
        if !obj.contains_key("quality") {
            obj.insert("quality".into(), Value::String("LOSSLESS".into()));
        }

        let _grant = self
            .manager
            .inner
            .environment()
            .grant_temporary_download_directory(self.cache_dir.as_path())
            .map_err(|e| CacheOnPlayError::Operation(format!("grant cache dir: {e}")))?;

        let raw_response = self
            .manager
            .inner
            .download_by_strategy(&payload.to_string(), &|| Ok(()))
            .map_err(CacheOnPlayError::Operation)?;

        let parsed: Value = serde_json::from_str(&raw_response)
            .map_err(|e| CacheOnPlayError::Operation(format!("invalid response json: {e}")))?;

        let success = parsed
            .get("success")
            .and_then(Value::as_bool)
            .unwrap_or(false);
        let file_path_str = parsed
            .get("file_path")
            .or_else(|| parsed.get("filePath"))
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_string();
        let error = parsed
            .get("error")
            .or_else(|| parsed.get("error_message"))
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_string();
        let provider = parsed
            .get("provider")
            .or_else(|| parsed.get("service"))
            .and_then(Value::as_str)
            .unwrap_or("mornye")
            .to_string();
        let audio_codec = parsed
            .get("audio_codec")
            .or_else(|| parsed.get("codec"))
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_string();
        let bit_depth = parsed
            .get("bit_depth")
            .and_then(Value::as_u64)
            .unwrap_or(0) as u32;
        let sample_rate = parsed
            .get("sample_rate")
            .and_then(Value::as_u64)
            .unwrap_or(0) as u32;

        if !success || file_path_str.is_empty() {
            return Ok(CacheOnPlayResult {
                success: false,
                file_path: String::new(),
                cache_hit: false,
                provider,
                audio_codec,
                bit_depth,
                sample_rate,
                error: if error.is_empty() {
                    "Mornye extension did not return a playable file".into()
                } else {
                    error
                },
            });
        }

        // Normalize filename into `<cache_dir>/<key_hash>.<ext>` if the extension
        // chose a different basename, so future cache lookups hit deterministically.
        let downloaded_path = PathBuf::from(&file_path_str);
        let final_path = normalize_cached_filename(&self.cache_dir, key_hash, &downloaded_path);
        touch_file(&final_path);

        let max_bytes = self.max_bytes.load(Ordering::Relaxed);
        let _ = evict_lru(&self.cache_dir, max_bytes, Some(&final_path));

        Ok(CacheOnPlayResult {
            success: true,
            file_path: final_path.to_string_lossy().into_owned(),
            cache_hit: false,
            provider,
            audio_codec,
            bit_depth,
            sample_rate,
            error: String::new(),
        })
    }
}

fn hash_key(track_key: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(track_key.as_bytes());
    let digest = hasher.finalize();
    let mut hex = String::with_capacity(32);
    for byte in &digest[..16] {
        use std::fmt::Write;
        let _ = write!(&mut hex, "{byte:02x}");
    }
    hex
}

fn find_cached_file(cache_dir: &Path, key_hash: &str) -> Option<PathBuf> {
    for ext in AUDIO_EXTENSIONS {
        let candidate = cache_dir.join(format!("{key_hash}.{ext}"));
        if let Ok(meta) = fs::metadata(&candidate)
            && meta.is_file()
            && meta.len() > 0
        {
            return Some(candidate);
        }
    }
    None
}

fn normalize_cached_filename(cache_dir: &Path, key_hash: &str, downloaded: &Path) -> PathBuf {
    let ext = downloaded
        .extension()
        .and_then(|e| e.to_str())
        .map(|s| s.to_ascii_lowercase())
        .filter(|s| AUDIO_EXTENSIONS.contains(&s.as_str()))
        .unwrap_or_else(|| "flac".into());
    let target = cache_dir.join(format!("{key_hash}.{ext}"));
    if downloaded == target {
        return target;
    }
    if fs::rename(downloaded, &target).is_ok() {
        return target;
    }
    downloaded.to_path_buf()
}

fn touch_file(path: &Path) {
    if let Ok(file) = fs::OpenOptions::new().write(true).open(path) {
        let _ = file.set_modified(SystemTime::now());
    }
}

fn compute_cache_stats(cache_dir: &Path) -> (u64, u64) {
    let Ok(entries) = fs::read_dir(cache_dir) else {
        return (0, 0);
    };
    let mut total_bytes = 0u64;
    let mut file_count = 0u64;
    for entry in entries.flatten() {
        if let Ok(meta) = entry.metadata()
            && meta.is_file()
        {
            total_bytes = total_bytes.saturating_add(meta.len());
            file_count += 1;
        }
    }
    (total_bytes, file_count)
}

fn clear_cache_dir(cache_dir: &Path) -> Result<u64, CacheOnPlayError> {
    let Ok(entries) = fs::read_dir(cache_dir) else {
        return Ok(0);
    };
    let mut freed = 0u64;
    for entry in entries.flatten() {
        if let Ok(meta) = entry.metadata()
            && meta.is_file()
            && fs::remove_file(entry.path()).is_ok()
        {
            freed = freed.saturating_add(meta.len());
        }
    }
    Ok(freed)
}

fn evict_lru(cache_dir: &Path, max_bytes: u64, keep: Option<&Path>) -> Result<u64, CacheOnPlayError> {
    let Ok(entries) = fs::read_dir(cache_dir) else {
        return Ok(0);
    };
    let mut files: Vec<(PathBuf, u64, SystemTime)> = Vec::new();
    let mut total = 0u64;
    for entry in entries.flatten() {
        let path = entry.path();
        if let Ok(meta) = entry.metadata()
            && meta.is_file()
        {
            let size = meta.len();
            let modified = meta.modified().unwrap_or(SystemTime::UNIX_EPOCH);
            total = total.saturating_add(size);
            files.push((path, size, modified));
        }
    }
    if total <= max_bytes {
        return Ok(0);
    }
    files.sort_by_key(|(_, _, modified)| *modified);
    let mut freed = 0u64;
    for (path, size, _) in files {
        if total <= max_bytes {
            break;
        }
        if keep.is_some_and(|k| k == path) {
            continue;
        }
        if fs::remove_file(&path).is_ok() {
            total = total.saturating_sub(size);
            freed = freed.saturating_add(size);
        }
    }
    Ok(freed)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::thread;
    use std::time::Duration;

    fn temp_dir(name: &str) -> PathBuf {
        let dir = std::env::temp_dir().join(format!(
            "levyra_mornye_cache_test_{name}_{}",
            std::process::id()
        ));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn hash_and_lookup_finds_cached_audio() {
        let dir = temp_dir("lookup");
        let hash = hash_key("yt:abc123");
        let file = dir.join(format!("{hash}.flac"));
        fs::write(&file, b"fLaC0123456789").unwrap();

        let found = find_cached_file(&dir, &hash).expect("should find cached flac");
        assert_eq!(found, file);

        let (bytes, count) = compute_cache_stats(&dir);
        assert_eq!(count, 1);
        assert_eq!(bytes, 14);

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn lru_eviction_removes_oldest_and_keeps_newest() {
        let dir = temp_dir("evict");
        let oldest = dir.join("aaa.flac");
        let middle = dir.join("bbb.flac");
        let newest = dir.join("ccc.flac");

        fs::write(&oldest, vec![1u8; 100]).unwrap();
        thread::sleep(Duration::from_millis(20));
        fs::write(&middle, vec![2u8; 100]).unwrap();
        thread::sleep(Duration::from_millis(20));
        fs::write(&newest, vec![3u8; 100]).unwrap();

        let freed = evict_lru(&dir, 150, Some(&newest)).unwrap();
        assert_eq!(freed, 200);
        assert!(!oldest.exists());
        assert!(!middle.exists());
        assert!(newest.exists());

        let cleared = clear_cache_dir(&dir).unwrap();
        assert_eq!(cleared, 100);
        assert_eq!(compute_cache_stats(&dir), (0, 0));

        let _ = fs::remove_dir_all(&dir);
    }
}

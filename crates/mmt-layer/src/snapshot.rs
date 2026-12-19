//! Complete live MMT snapshot with deterministic SHA-256 cache-busting fingerprint
//! and side-aware profile queries (`Server`, `Client`, `Both`).

use std::fs;
use std::path::{Path, PathBuf};

use crate::changes::ChangeGraph;
use crate::knowledge::KnowledgeBase;
use crate::root::{MmtError, MmtRoot};
use crate::sha256::Sha256;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum RuntimeSide {
    Server,
    Client,
    Both,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LayerFingerprint {
    pub sha256_hex: String,
    pub hashed_files: usize,
}

#[derive(Debug, Clone)]
pub struct MmtSnapshot {
    pub root: MmtRoot,
    pub side: RuntimeSide,
    pub knowledge: KnowledgeBase,
    pub changes: ChangeGraph,
    pub fingerprint: LayerFingerprint,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct MmtSummary {
    pub side: RuntimeSide,
    pub fingerprint_short: String,
    pub indexed_versions: usize,
    pub change_steps: usize,
    pub loader_rules: usize,
    pub fix_rules: usize,
    pub active_renames: usize,
    pub structural_recipes: usize,
    pub client_structural_recipes: usize,
    pub perf_patterns: usize,
    pub pack_fixes: usize,
}

impl MmtSnapshot {
    pub fn load(root: MmtRoot, side: RuntimeSide) -> Result<Self, MmtError> {
        let knowledge = KnowledgeBase::load(&root)?;
        let changes = ChangeGraph::load(&root)?;
        let fingerprint = compute_fingerprint(&root, &changes)?;
        Ok(Self {
            root,
            side,
            knowledge,
            changes,
            fingerprint,
        })
    }

    pub fn load_default(side: RuntimeSide) -> Result<Self, MmtError> {
        let root = MmtRoot::discover(None)?;
        Self::load(root, side)
    }

    pub fn summary(&self) -> MmtSummary {
        MmtSummary {
            side: self.side,
            fingerprint_short: self.fingerprint.sha256_hex[..16].to_string(),
            indexed_versions: self.changes.versions.indexed_ids().len(),
            change_steps: self.changes.step_count(),
            loader_rules: self.knowledge.loaders.total_rule_count(),
            fix_rules: self.knowledge.fixes.rules.len(),
            active_renames: self.knowledge.active_renames().len(),
            structural_recipes: self.knowledge.structural.len(),
            client_structural_recipes: self.knowledge.client_structural_recipes().len(),
            perf_patterns: self.knowledge.perf_patterns.patterns.len(),
            pack_fixes: self.knowledge.pack_fixes.fixes.len(),
        }
    }

    /// Derive a downstream cache key (for server AOT `.o` objects or client baked
    /// models/atlases/AOT objects) that automatically invalidates whenever MMT
    /// knowledge or change maps are updated.
    pub fn derive_cache_key(&self, artifact_sha256: &str, target_version: &str, loader: &str) -> String {
        let mut h = Sha256::new();
        h.update(b"mmt-layer-cache-v1\0");
        h.update(match self.side {
            RuntimeSide::Server => b"server\0" as &[u8],
            RuntimeSide::Client => b"client\0",
            RuntimeSide::Both => b"both\0",
        });
        h.update(self.fingerprint.sha256_hex.as_bytes());
        h.update(b"\0");
        h.update(target_version.as_bytes());
        h.update(b"\0");
        h.update(loader.as_bytes());
        h.update(b"\0");
        h.update(artifact_sha256.as_bytes());
        h.finalize_hex()
    }
}

/// Versioned knowledge contracts in `knowledge/` whose contents must bust
/// downstream caches exactly like the fixed catalogues above. Matched by
/// filename prefix so a new version (e.g. `registry-1.22.json`) is picked up
/// without a code change, while older checkouts that predate a family simply
/// contribute no files for it.
const VERSIONED_KNOWLEDGE_PREFIXES: [&str; 3] = [
    "registry-",
    "crafting-remainders-",
    "neoforge-network-",
];

fn versioned_knowledge_files(kdir: &Path) -> Result<Vec<PathBuf>, MmtError> {
    let entries = match fs::read_dir(kdir) {
        Ok(entries) => entries,
        // Older/minimal fixtures may not have a knowledge directory at all;
        // they contribute no versioned contracts rather than failing to load.
        Err(source) if source.kind() == std::io::ErrorKind::NotFound => return Ok(Vec::new()),
        Err(source) => {
            return Err(MmtError::Io {
                path: kdir.to_path_buf(),
                source,
            })
        }
    };
    let mut files = Vec::new();
    for entry in entries {
        let entry = entry.map_err(|source| MmtError::Io {
            path: kdir.to_path_buf(),
            source,
        })?;
        let path = entry.path();
        if !path.is_file() || path.extension().and_then(|e| e.to_str()) != Some("json") {
            continue;
        }
        let Some(name) = path.file_name().and_then(|n| n.to_str()) else {
            continue;
        };
        if VERSIONED_KNOWLEDGE_PREFIXES
            .iter()
            .any(|prefix| name.starts_with(prefix))
        {
            files.push(path);
        }
    }
    // read_dir order is unspecified; sort by file name so the aggregate hash
    // depends only on the contract set and contents, never on enumeration.
    files.sort_by(|a, b| a.file_name().cmp(&b.file_name()));
    Ok(files)
}

fn compute_fingerprint(root: &MmtRoot, changes: &ChangeGraph) -> Result<LayerFingerprint, MmtError> {
    let kdir = root.knowledge_dir();
    let cdir = root.changes_dir();
    let mut files: Vec<PathBuf> = vec![
        kdir.join("loaders.json"),
        kdir.join("fixes.json"),
        kdir.join("renames.json"),
        kdir.join("structural.json"),
        kdir.join("perf-patterns.json"),
        kdir.join("pack-fixes.json"),
        cdir.join("versions.json"),
        cdir.join("index.json"),
    ];
    for step in changes.step_paths() {
        files.push(step.to_path_buf());
    }
    files.extend(versioned_knowledge_files(&kdir)?);
    files.sort();
    files.dedup();

    let mut hasher = Sha256::new();
    for path in &files {
        let rel = path
            .strip_prefix(root.path())
            .unwrap_or(path)
            .to_string_lossy()
            .replace('\\', "/");
        hasher.update(rel.as_bytes());
        hasher.update(b"\0");
        let bytes = fs::read(path).map_err(|source| MmtError::Io {
            path: path.clone(),
            source,
        })?;
        hasher.update(&bytes);
        hasher.update(b"\0");
    }

    Ok(LayerFingerprint {
        sha256_hex: hasher.finalize_hex(),
        hashed_files: files.len(),
    })
}

/// Helper for tests and tools to hash arbitrary bytes (e.g. a mod jar or resource pack).
pub fn hash_file_sha256(path: &Path) -> Result<String, MmtError> {
    let bytes = fs::read(path).map_err(|source| MmtError::Io {
        path: path.to_path_buf(),
        source,
    })?;
    Ok(crate::sha256::sha256_hex(&bytes))
}

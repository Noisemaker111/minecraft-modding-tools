//! Locates the live `modding-accelerator` (MMT) checkout so both MC Hyper and
//! MC Client Hyper ingest the single upstream source of truth without copying data.

use std::fmt;
use std::path::{Path, PathBuf};

#[derive(Debug)]
pub enum MmtError {
    RootNotFound { searched: Vec<PathBuf> },
    Io { path: PathBuf, source: std::io::Error },
    Json { path: PathBuf, source: serde_json::Error },
    RouteNotFound { from: String, to: String },
}

impl fmt::Display for MmtError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::RootNotFound { searched } => {
                write!(f, "could not locate modding-accelerator root (searched: ")?;
                for (i, p) in searched.iter().enumerate() {
                    if i > 0 {
                        write!(f, ", ")?;
                    }
                    write!(f, "{}", p.display())?;
                }
                write!(f, ")")
            }
            Self::Io { path, source } => write!(f, "I/O error reading {}: {source}", path.display()),
            Self::Json { path, source } => {
                write!(f, "JSON parse error in {}: {source}", path.display())
            }
            Self::RouteNotFound { from, to } => {
                write!(f, "no MMT version route from {from} to {to}")
            }
        }
    }
}

impl std::error::Error for MmtError {}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct MmtRoot {
    root: PathBuf,
}

impl MmtRoot {
    /// Discover the live MMT checkout in deterministic order:
    /// 1. Explicit path argument
    /// 2. `MMT_ROOT` environment variable
    /// 3. Compile-time checkout owning `crates/mmt-layer`
    /// 4. Sibling `../modding-accelerator` relative to current working directory
    pub fn discover(explicit: Option<&Path>) -> Result<Self, MmtError> {
        let mut searched = Vec::new();
        if let Some(p) = explicit {
            if is_valid_mmt_root(p) {
                return Ok(Self {
                    root: p.to_path_buf(),
                });
            }
            searched.push(p.to_path_buf());
        }
        if let Ok(env_root) = std::env::var("MMT_ROOT") {
            let p = PathBuf::from(env_root);
            if is_valid_mmt_root(&p) {
                return Ok(Self { root: p });
            }
            searched.push(p);
        }
        let manifest_dir = Path::new(env!("CARGO_MANIFEST_DIR"));
        if let Some(repo_root) = manifest_dir.parent().and_then(Path::parent) {
            if is_valid_mmt_root(repo_root) {
                return Ok(Self {
                    root: repo_root.to_path_buf(),
                });
            }
            searched.push(repo_root.to_path_buf());
        }
        if let Ok(cwd) = std::env::current_dir() {
            let sibling = cwd.join("../modding-accelerator");
            if is_valid_mmt_root(&sibling) {
                return Ok(Self { root: sibling });
            }
            searched.push(sibling);
        }
        Err(MmtError::RootNotFound { searched })
    }

    pub fn path(&self) -> &Path {
        &self.root
    }

    pub fn knowledge_dir(&self) -> PathBuf {
        self.root.join("knowledge")
    }

    pub fn changes_dir(&self) -> PathBuf {
        self.root.join("coverage").join("changes")
    }

    /// Path to the live `mmt` CLI launcher in this checkout (`mmt.cmd` on Windows, `mmt` on Unix).
    pub fn cli_executable(&self) -> PathBuf {
        if cfg!(windows) {
            self.root.join("mmt.cmd")
        } else {
            self.root.join("mmt")
        }
    }
}

pub fn is_valid_mmt_root(dir: &Path) -> bool {
    dir.join("knowledge").join("loaders.json").is_file()
        && dir.join("coverage").join("changes").join("index.json").is_file()
}

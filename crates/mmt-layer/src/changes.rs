//! Parses MMT's `coverage/changes/` catalog (`versions.json`, `index.json`, and
//! individual `FROM__TO.json` step files spanning 1.7.10 through 26.3) and computes
//! shortest multi-hop upgrade/downgrade routes between any two indexed releases.

use std::collections::{BTreeMap, BTreeSet, VecDeque};
use std::fs;
use std::path::{Path, PathBuf};

use serde::Deserialize;

use crate::root::{MmtError, MmtRoot};

#[derive(Debug, Clone, Deserialize)]
pub struct VersionCatalog {
    pub source: String,
    pub versions: Vec<VersionEntry>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct VersionEntry {
    pub id: String,
    pub released: String,
    pub status: String,
    #[serde(default)]
    pub names: Option<String>,
    #[serde(default)]
    pub classes: Option<u32>,
    #[serde(default)]
    pub methods: Option<u32>,
    #[serde(default)]
    pub fields: Option<u32>,
}

impl VersionCatalog {
    pub fn indexed_ids(&self) -> Vec<&str> {
        self.versions
            .iter()
            .filter(|v| v.status == "indexed")
            .map(|v| v.id.as_str())
            .collect()
    }

    pub fn is_indexed(&self, id: &str) -> bool {
        self.versions
            .iter()
            .any(|v| v.id == id && v.status == "indexed")
    }
}

#[derive(Debug, Clone, Deserialize)]
pub struct ChangeIndex {
    pub generated: String,
    pub families: FamilySection,
}

#[derive(Debug, Clone, Deserialize)]
pub struct FamilySection {
    pub threshold: f64,
    pub list: Vec<VersionFamily>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct VersionFamily {
    pub id: String,
    pub versions: Vec<String>,
    pub hub: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct StepCounts {
    #[serde(rename = "classesAdded", default)]
    pub classes_added: u32,
    #[serde(rename = "classesRemoved", default)]
    pub classes_removed: u32,
    #[serde(rename = "classesRenamed", default)]
    pub classes_renamed: u32,
    #[serde(rename = "methodsAdded", default)]
    pub methods_added: u32,
    #[serde(rename = "methodsRemoved", default)]
    pub methods_removed: u32,
    #[serde(rename = "methodsRenamed", default)]
    pub methods_renamed: u32,
    #[serde(rename = "methodsChanged", default)]
    pub methods_changed: u32,
    #[serde(rename = "fieldsAdded", default)]
    pub fields_added: u32,
    #[serde(rename = "fieldsRemoved", default)]
    pub fields_removed: u32,
    #[serde(rename = "fieldsRenamed", default)]
    pub fields_renamed: u32,
    #[serde(rename = "fieldsChanged", default)]
    pub fields_changed: u32,
}

#[derive(Debug, Clone, Deserialize)]
pub struct ChangeStep {
    pub from: String,
    pub to: String,
    pub names: String,
    pub linked: String,
    #[serde(rename = "breakingShare", default)]
    pub breaking_share: f64,
    pub counts: StepCounts,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct StepEdge {
    pub from: String,
    pub to: String,
    pub file_name: String,
    pub reversed: bool,
}

#[derive(Debug, Clone)]
pub struct ChangeGraph {
    pub versions: VersionCatalog,
    pub index: ChangeIndex,
    /// Undirected adjacency list derived directly from `coverage/changes/<from>__<to>.json` files.
    step_files: Vec<(String, String, PathBuf)>,
}

impl ChangeGraph {
    pub fn load(root: &MmtRoot) -> Result<Self, MmtError> {
        let dir = root.changes_dir();
        let versions: VersionCatalog = read_json(&dir.join("versions.json"))?;
        let index: ChangeIndex = read_json(&dir.join("index.json"))?;

        let mut step_files = Vec::new();
        let entries = fs::read_dir(&dir).map_err(|source| MmtError::Io {
            path: dir.clone(),
            source,
        })?;
        for entry in entries {
            let entry = entry.map_err(|source| MmtError::Io {
                path: dir.clone(),
                source,
            })?;
            let path = entry.path();
            if path.extension().and_then(|e| e.to_str()) != Some("json") {
                continue;
            }
            let Some(stem) = path.file_stem().and_then(|s| s.to_str()) else {
                continue;
            };
            if let Some((from, to)) = stem.split_once("__") {
                step_files.push((from.to_string(), to.to_string(), path));
            }
        }
        step_files.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| a.1.cmp(&b.1)));

        Ok(Self {
            versions,
            index,
            step_files,
        })
    }

    pub fn step_count(&self) -> usize {
        self.step_files.len()
    }

    pub fn step_paths(&self) -> Vec<&Path> {
        self.step_files.iter().map(|(_, _, p)| p.as_path()).collect()
    }

    pub fn load_step(&self, from: &str, to: &str) -> Result<ChangeStep, MmtError> {
        for (f, t, path) in &self.step_files {
            if f == from && t == to {
                return read_json(path);
            }
        }
        Err(MmtError::RouteNotFound {
            from: from.to_string(),
            to: to.to_string(),
        })
    }

    /// Find the shortest hop sequence between any two indexed Minecraft versions.
    pub fn route(&self, from: &str, to: &str) -> Result<Vec<StepEdge>, MmtError> {
        if from == to {
            return Ok(Vec::new());
        }
        let mut adj: BTreeMap<&str, Vec<StepEdge>> = BTreeMap::new();
        for (a, b, path) in &self.step_files {
            let file_name = path
                .file_name()
                .and_then(|n| n.to_str())
                .unwrap_or_default()
                .to_string();
            adj.entry(a.as_str()).or_default().push(StepEdge {
                from: a.clone(),
                to: b.clone(),
                file_name: file_name.clone(),
                reversed: false,
            });
            adj.entry(b.as_str()).or_default().push(StepEdge {
                from: b.clone(),
                to: a.clone(),
                file_name,
                reversed: true,
            });
        }

        let mut visited: BTreeSet<String> = BTreeSet::new();
        let mut queue: VecDeque<(String, Vec<StepEdge>)> = VecDeque::new();
        visited.insert(from.to_string());
        queue.push_back((from.to_string(), Vec::new()));

        while let Some((node, path)) = queue.pop_front() {
            if let Some(edges) = adj.get(node.as_str()) {
                for edge in edges {
                    if !visited.insert(edge.to.clone()) {
                        continue;
                    }
                    let mut next = path.clone();
                    next.push(edge.clone());
                    if edge.to == to {
                        return Ok(next);
                    }
                    queue.push_back((edge.to.clone(), next));
                }
            }
        }

        Err(MmtError::RouteNotFound {
            from: from.to_string(),
            to: to.to_string(),
        })
    }
}

pub(crate) fn read_json<T: for<'de> Deserialize<'de>>(path: &Path) -> Result<T, MmtError> {
    let raw = fs::read_to_string(path).map_err(|source| MmtError::Io {
        path: path.to_path_buf(),
        source,
    })?;
    serde_json::from_str(&raw).map_err(|source| MmtError::Json {
        path: path.to_path_buf(),
        source,
    })
}

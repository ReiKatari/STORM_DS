use chrono::Utc;

use crate::models::NoteEntry;
use crate::storage;

pub fn list_notes(game_id: Option<&str>, q: Option<&str>) -> Vec<NoteEntry> {
    let mut items = storage::load_notes();
    if let Some(gid) = game_id.filter(|s| !s.is_empty() && *s != "all") {
        if gid == "global" {
            items.retain(|n| n.game_id.as_deref().unwrap_or("").is_empty());
        } else {
            items.retain(|n| n.game_id.as_deref() == Some(gid));
        }
    }
    if let Some(search) = q.map(|s| s.trim().to_ascii_lowercase()).filter(|s| !s.is_empty()) {
        items.retain(|n| {
            n.title.to_ascii_lowercase().contains(&search)
                || n.content.to_ascii_lowercase().contains(&search)
                || n.game_title.to_ascii_lowercase().contains(&search)
                || n.tags.iter().any(|t| t.to_ascii_lowercase().contains(&search))
        });
    }
    items.sort_by(|a, b| b.pinned.cmp(&a.pinned).then_with(|| b.updated_at.cmp(&a.updated_at)));
    items
}

pub fn upsert_note(mut note: NoteEntry) -> Result<NoteEntry, String> {
    let mut items = storage::load_notes();
    let now = Utc::now().to_rfc3339();
    if note.id.trim().is_empty() {
        note.id = format!("note_{:08x}", rand::random::<u32>());
        note.created_at = now.clone();
    }
    if note.color.trim().is_empty() {
        note.color = "#8b5cf6".to_string();
    }
    note.updated_at = now;
    if let Some(pos) = items.iter().position(|n| n.id == note.id) {
        if note.created_at.is_empty() {
            note.created_at = items[pos].created_at.clone();
        }
        items[pos] = note.clone();
    } else {
        if note.created_at.is_empty() {
            note.created_at = note.updated_at.clone();
        }
        items.push(note.clone());
    }
    storage::save_notes(&items)?;
    Ok(note)
}

pub fn delete_note(id: &str) -> Result<bool, String> {
    let mut items = storage::load_notes();
    let before = items.len();
    items.retain(|n| n.id != id);
    if items.len() != before {
        storage::save_notes(&items)?;
        Ok(true)
    } else {
        Ok(false)
    }
}

pub fn export_markdown(notes: &[NoteEntry]) -> String {
    let mut md = String::from("# STORM Notes Export\n\n");
    for n in notes {
        md.push_str(&format!("## {}\n", n.title.replace(['\u{2012}', '\u{2013}', '\u{2014}', '\u{2015}'], "-")));
        if !n.game_title.is_empty() {
            md.push_str(&format!("- Game: {}\n", n.game_title));
        }
        if !n.tags.is_empty() {
            md.push_str(&format!("- Tags: {}\n", n.tags.join(", ")));
        }
        md.push_str(&format!("- Updated: {}\n\n", n.updated_at));
        md.push_str(&n.content.replace(['\u{2012}', '\u{2013}', '\u{2014}', '\u{2015}'], "-"));
        md.push_str("\n\n---\n\n");
    }
    md
}

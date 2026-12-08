-- V002: category availability.
-- Decided 2026-12-08 (see wiki/open-decisions.md): a category has an
-- availability switch separate from archive, mirroring menu_items. Archive
-- means retired; available = 0 means "off for now" and hides the category's
-- items from new orders.
ALTER TABLE categories
  ADD COLUMN available INTEGER NOT NULL DEFAULT 1 CHECK (available IN (0,1));

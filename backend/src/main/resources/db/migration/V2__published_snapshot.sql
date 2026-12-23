ALTER TABLE projects ADD COLUMN published_profile_json TEXT;
ALTER TABLE projects ADD COLUMN published_site_json TEXT;
UPDATE projects SET published_profile_json=profile_json, published_site_json=site_json WHERE state='PUBLISHED';

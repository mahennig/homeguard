-- Latest report per PC agent. Only one is kept: history lives in snapshots and findings.
alter table agent_device add column last_report jsonb;

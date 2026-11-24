-- Pops the oldest member of the first non-empty sorted set.
-- KEYS: waiting-line sorted sets, in priority order.
-- Returns the ticket id, or nil when every line is empty.
for _, key in ipairs(KEYS) do
  local popped = redis.call('ZPOPMIN', key)
  if #popped > 0 then
    return popped[1]
  end
end
return false

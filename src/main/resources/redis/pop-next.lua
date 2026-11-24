-- Picks and removes the next ticket for a counter, atomically.
--
-- KEYS[1]   private line of the counter (tickets transferred to it): always first
-- KEYS[2]   weighted round-robin state (HASH: queue index -> current weight)
-- KEYS[3..] waiting lines (ZSET, score = issue time), in the counter's priority order
-- ARGV[1]   'STRICT_PRIORITY' or 'WEIGHTED'
-- ARGV[2..] weight of each waiting line, same order as KEYS[3..]
--
-- Returns the ticket id, or false when nothing is waiting.

local direct = redis.call('ZPOPMIN', KEYS[1])
if #direct > 0 then
  return direct[1]
end

local lines = #KEYS - 2

if ARGV[1] == 'STRICT_PRIORITY' then
  for i = 1, lines do
    local popped = redis.call('ZPOPMIN', KEYS[i + 2])
    if #popped > 0 then
      return popped[1]
    end
  end
  return false
end

-- Smooth weighted round-robin (same algorithm as nginx) among NON-EMPTY lines:
-- every candidate gains its weight; the highest wins and pays back the total.
local total = 0
local best = nil
local bestWeight = nil
local current = {}
for i = 1, lines do
  if redis.call('ZCARD', KEYS[i + 2]) > 0 then
    local weight = tonumber(ARGV[i + 1])
    local value = tonumber(redis.call('HGET', KEYS[2], tostring(i)) or '0') + weight
    current[i] = value
    total = total + weight
    if best == nil or value > bestWeight then
      best = i
      bestWeight = value
    end
  end
end

if best == nil then
  return false
end

current[best] = current[best] - total
for i, value in pairs(current) do
  redis.call('HSET', KEYS[2], tostring(i), tostring(value))
end
return redis.call('ZPOPMIN', KEYS[best + 2])[1]

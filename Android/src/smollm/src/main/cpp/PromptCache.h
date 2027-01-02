#pragma once

#include <algorithm>
#include <cstddef>
#include <vector>

// The last sampled token may not have been decoded yet. The cache length,
// rather than the transcript length, bounds the reusable prefix.
template<class Token>
size_t reusablePrefix(const std::vector<Token>& previous, const std::vector<Token>& prompt,
                      size_t decoded, bool recurrent = false, int minPosition = 0) {
    if (prompt.empty() || decoded > previous.size()) return 0;
    // A recurrent cell only stores the final state. A hybrid's min position
    // therefore advances on every decode, even when the whole history is valid.
    // Resume exactly at that state or rebuild. Never rewind into a partial match.
    if (recurrent) {
        return decoded < prompt.size() &&
               std::equal(previous.begin(), previous.begin() + decoded, prompt.begin())
            ? decoded : 0;
    }
    if (minPosition != 0) return 0;
    // Always decode at least the last token to refresh next-token logits.
    const size_t limit = std::min(decoded, prompt.size() - 1);
    size_t i = 0;
    while (i < limit && previous[i] == prompt[i]) ++i;
    return i;
}

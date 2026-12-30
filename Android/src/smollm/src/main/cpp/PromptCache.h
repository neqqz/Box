#pragma once

#include <algorithm>
#include <cstddef>
#include <vector>

// The last sampled token may not have been decoded yet. The cache length,
// rather than the transcript length, bounds the reusable prefix.
template<class Token>
size_t reusablePrefix(const std::vector<Token>& previous, const std::vector<Token>& prompt,
                      size_t decoded) {
    if (prompt.empty() || decoded > previous.size()) return 0;
    // Always decode at least the last token to refresh next-token logits.
    const size_t limit = std::min(decoded, prompt.size() - 1);
    size_t i = 0;
    while (i < limit && previous[i] == prompt[i]) ++i;
    return i;
}

#include "../../main/cpp/PromptCache.h"
#include <cassert>

int main() {
    using Tokens = std::vector<int>;
    const Tokens old{1, 2, 3, 4};
    assert(reusablePrefix(old, Tokens{}, 4) == 0);
    assert(reusablePrefix(old, Tokens{9, 2}, 4) == 0);
    assert(reusablePrefix(old, Tokens{1, 2, 8}, 4) == 2);
    assert(reusablePrefix(old, old, 4) == 3);
    assert(reusablePrefix(old, Tokens{1, 2}, 4) == 1);
    assert(reusablePrefix(old, Tokens{1, 2, 3, 4, 5}, 3) == 3);
    assert(reusablePrefix(old, old, 8) == 0);
    Tokens history(3072, 1);
    Tokens prompt = history;
    prompt.insert(prompt.end(), 32, 2);
    assert(prompt.size() - reusablePrefix(history, prompt, history.size()) == 32);
    assert(prompt.size() - reusablePrefix(history, prompt, history.size(), true, 3071) == 32);
    assert(reusablePrefix(history, prompt, history.size(), false, 3071) == 0);
    assert(reusablePrefix(old, old, 4, true, 3) == 0);
    assert(reusablePrefix(old, Tokens{1, 2, 8, 4, 5}, 4, true, 3) == 0);
    assert(reusablePrefix(old, Tokens{1, 2, 3, 5}, 3, true, 2) == 3);
    assert(reusablePrefix(old, Tokens{1, 2}, 4, true, 3) == 0);
}

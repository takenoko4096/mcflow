
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>

#include "tree_sitter/parser.h"

enum TokenType {
    COMMAND_START,
    COMMAND_PART,
    TOP_LEVEL_COMMENT_COMMAND,
    INNER_COMMENT_COMMAND,
    TRIVIA
};

typedef struct {
    bool command_open;
    bool continuation_pending;
} Scanner;

static bool is_newline(int32_t c) {
    return c == '\n' || c == '\r';
}

static bool is_horizontal_space(int32_t c) {
    return c == ' ' || c == '\t';
}

static void advance(TSLexer *lexer) {
    lexer->advance(lexer, false);
}

static void consume_newline(TSLexer *lexer) {
    int32_t first = lexer->lookahead;
    advance(lexer);

    if (first == '\r' && lexer->lookahead == '\n') {
        advance(lexer);
    }
}

/*
 * コメントの先読み処理
 *
 * mark_end() や result_symbol は変更しない。
 * 入力位置だけを進める。
 */

// "#::" の直後から呼び出す。
static bool probe_block_comment(TSLexer *lexer) {
    uint32_t depth = 1;

    while (!lexer->eof(lexer) && depth > 0) {
        if (lexer->lookahead == '#') {
            advance(lexer);

            if (lexer->lookahead == ':') {
                advance(lexer);

                if (lexer->lookahead == ':') {
                    advance(lexer);
                    depth++;
                }
            }

            continue;
        }

        if (lexer->lookahead == ':') {
            advance(lexer);

            if (lexer->lookahead == ':') {
                advance(lexer);

                if (lexer->lookahead == '#') {
                    advance(lexer);
                    depth--;
                }
            }

            continue;
        }

        advance(lexer);
    }

    return depth == 0;
}

// '#' の位置から呼び出す。
static bool probe_comment(TSLexer *lexer) {
    advance(lexer); // '#'

    // コメントコマンド
    if (lexer->lookahead == '/') {
        advance(lexer);

        while (!lexer->eof(lexer) && !is_newline(lexer->lookahead)) {
            advance(lexer);
        }

        return true;
    }

    // ブロックコメント
    if (lexer->lookahead == ':') {
        advance(lexer);

        if (lexer->lookahead == ':') {
            advance(lexer);
            return probe_block_comment(lexer);
        }
    }

    // 通常の行コメント
    while (!lexer->eof(lexer) && !is_newline(lexer->lookahead)) {
        advance(lexer);
    }

    return true;
}

/*
 * 行継続の成立条件を先読みする。
 *
 * 許可:
 * - 水平スペース
 * - 通常の行コメント
 * - ブロックコメント
 * - コメントコマンド
 *
 * 水平スペースとコメントの繰り返しも許可する。
 *
 * 改行そのものは消費しない。
 */
static bool probe_continuation_tail(TSLexer *lexer) {
    while (!lexer->eof(lexer)) {
        // 水平スペース
        while (is_horizontal_space(lexer->lookahead)) {
            advance(lexer);
        }

        // 改行に到達
        if (is_newline(lexer->lookahead)) {
            return true;
        }

        // コメント以外の文字が存在する
        if (lexer->lookahead != '#') {
            return false;
        }

        if (!probe_comment(lexer)) {
            return false;
        }
    }

    // EOF では行継続として成立しない
    return false;
}

/*
 * 実際のコメント・空白処理
 */

static bool scan_line_comment(Scanner *scanner, TSLexer *lexer) {
    // 先頭の '#' は消費済み
    while (!lexer->eof(lexer) && !is_newline(lexer->lookahead)) {
        advance(lexer);
    }

    lexer->mark_end(lexer);
    lexer->result_symbol = TRIVIA;
    return true;
}

static bool scan_block_comment(Scanner *scanner, TSLexer *lexer) {
    // 開始の "#::" は消費済み
    uint32_t depth = 1;

    while (!lexer->eof(lexer) && depth > 0) {
        if (lexer->lookahead == '#') {
            advance(lexer);

            if (lexer->lookahead == ':') {
                advance(lexer);

                if (lexer->lookahead == ':') {
                    advance(lexer);
                    depth++;
                }
            }

            continue;
        }

        if (lexer->lookahead == ':') {
            advance(lexer);

            if (lexer->lookahead == ':') {
                advance(lexer);

                if (lexer->lookahead == '#') {
                    advance(lexer);
                    depth--;
                }
            }

            continue;
        }

        advance(lexer);
    }

    lexer->mark_end(lexer);
    lexer->result_symbol = TRIVIA;
    return true;
}

/*
 * 行継続処理
 *
 * '\' だけをトークンとして確定し、
 * その後ろを先読みして行継続の成立を確認する。
 *
 * 成立:
 *   TRIVIA として '\' を返す。
 *   continuation_pending = true
 *
 * 不成立:
 *   COMMAND_PART として '\' を返す。
 *   通常のエスケープなら後続文字も消費する。
 *
 * 先読みした空白・コメントは消費済みトークンに含めない。
 */
static bool scan_continuation(
        Scanner *scanner,
        TSLexer *lexer,
        const bool *valid_symbols) {

    if (!scanner->command_open || scanner->continuation_pending) {
        return false;
    }

    advance(lexer); // '\'

    // トークン終端を '\' の直後に設定
    lexer->mark_end(lexer);

    // EOF
    if (lexer->eof(lexer)) {
        if (!valid_symbols[COMMAND_PART]) {
            return false;
        }

        lexer->result_symbol = COMMAND_PART;
        return true;
    }

    // 通常のエスケープ
    // '\' の直後が空白・改行・コメント開始ではない場合
    if (!is_horizontal_space(lexer->lookahead)
            && !is_newline(lexer->lookahead)
            && lexer->lookahead != '#') {

        if (!valid_symbols[COMMAND_PART]) {
            return false;
        }

        advance(lexer);
        lexer->mark_end(lexer);

        lexer->result_symbol = COMMAND_PART;
        return true;
    }

    // '\' の後ろが空白・コメント・改行だけで構成されるか確認
    if (!probe_continuation_tail(lexer)) {
        if (!valid_symbols[COMMAND_PART]) {
            return false;
        }

        // 行継続ではない。
        // mark_end は '\' の直後のまま。
        lexer->result_symbol = COMMAND_PART;
        return true;
    }

    if (!valid_symbols[TRIVIA]) {
        return false;
    }

    scanner->continuation_pending = true;
    lexer->result_symbol = TRIVIA;
    return true;
}

static bool scan_comment_or_trivia(
        Scanner *scanner,
        TSLexer *lexer,
        const bool *valid_symbols) {

    // 水平スペース
    if (is_horizontal_space(lexer->lookahead)) {
        do {
            advance(lexer);
        }
        while (is_horizontal_space(lexer->lookahead));

        lexer->mark_end(lexer);
        lexer->result_symbol = TRIVIA;
        return true;
    }

    // 行継続
    if (lexer->lookahead == '\\') {
        return scan_continuation(scanner, lexer, valid_symbols);
    }

    // コメント
    if (lexer->lookahead == '#') {
        advance(lexer);

        if (lexer->lookahead == '/') {
            // コメントコマンド
            if (scanner->command_open) {
                if (!valid_symbols[INNER_COMMENT_COMMAND]) {
                    return false;
                }

                advance(lexer);

                while (!lexer->eof(lexer)
                        && !is_newline(lexer->lookahead)) {
                    advance(lexer);
                }

                lexer->mark_end(lexer);
                lexer->result_symbol = INNER_COMMENT_COMMAND;
                return true;
            }

            if (!valid_symbols[TOP_LEVEL_COMMENT_COMMAND]) {
                return false;
            }

            advance(lexer);

            while (!lexer->eof(lexer)
                    && !is_newline(lexer->lookahead)) {
                advance(lexer);
            }

            lexer->mark_end(lexer);
            lexer->result_symbol = TOP_LEVEL_COMMENT_COMMAND;
            return true;
        }

        if (lexer->lookahead == ':') {
            advance(lexer);

            if (lexer->lookahead == ':') {
                advance(lexer);
                return scan_block_comment(scanner, lexer);
            }
        }

        // 通常の行コメント
        return scan_line_comment(scanner, lexer);
    }

    // 改行
    if (is_newline(lexer->lookahead)) {
        consume_newline(lexer);

        if (scanner->continuation_pending) {
            // 継続先の改行。コマンドは閉じない。
            scanner->continuation_pending = false;
        }
        else if (scanner->command_open) {
            scanner->command_open = false;
        }

        lexer->mark_end(lexer);
        lexer->result_symbol = TRIVIA;
        return true;
    }

    return false;
}

/*
 * 通常のコマンド文字列
 */

static bool scan_command_content(
        Scanner *scanner,
        TSLexer *lexer,
        const bool *valid_symbols) {

    bool is_start = !scanner->command_open;

    if (is_start) {
        if (!valid_symbols[COMMAND_START]) {
            return false;
        }
    }
    else {
        if (!valid_symbols[COMMAND_PART]) {
            return false;
        }
    }

    bool in_quote = false;
    bool consumed = false;

    while (!lexer->eof(lexer)) {
        int32_t c = lexer->lookahead;

        if (!in_quote) {
            if (c == '#' || is_newline(c)
                    || is_horizontal_space(c)) {
                break;
            }

            if (c == '\\') {
                bool had_content = consumed;

                advance(lexer);

                if (had_content) {
                    /*
                     * '\' の後ろが空白・改行・コメントなら、
                     * 現在のトークンを '\' の直前で終了する。
                     *
                     * 次回の scan で scan_continuation() が
                     * 行継続として成立するか判定する。
                     */
                    if (is_horizontal_space(lexer->lookahead)
                            || is_newline(lexer->lookahead)
                            || lexer->lookahead == '#') {

                        scanner->command_open = true;
                        scanner->continuation_pending = false;

                        lexer->result_symbol =
                                is_start ? COMMAND_START : COMMAND_PART;

                        // mark_end は '\' の直前のまま
                        return true;
                    }
                }
                else if (is_newline(lexer->lookahead)) {
                    // コマンド開始位置の '\' は継続にならない
                    consumed = true;
                    lexer->mark_end(lexer);
                    continue;
                }
                else if (is_horizontal_space(lexer->lookahead)
                        || lexer->lookahead == '#') {
                    // コマンド開始位置では行継続を認識しない
                    consumed = true;
                    lexer->mark_end(lexer);
                    continue;
                }

                // 通常のエスケープ
                if (!lexer->eof(lexer)) {
                    advance(lexer);
                }

                consumed = true;
                lexer->mark_end(lexer);
                continue;
            }

            if (c == '"') {
                in_quote = true;
                advance(lexer);
                consumed = true;
                lexer->mark_end(lexer);
                continue;
            }

            advance(lexer);
            consumed = true;
            lexer->mark_end(lexer);
            continue;
        }

        // 引用符内ではコメント・行継続を認識しない
        if (is_newline(c)) {
            break;
        }

        if (c == '\\') {
            advance(lexer);
            consumed = true;

            if (!lexer->eof(lexer)
                    && !is_newline(lexer->lookahead)) {
                advance(lexer);
            }

            lexer->mark_end(lexer);
            continue;
        }

        if (c == '"') {
            in_quote = false;
        }

        advance(lexer);
        consumed = true;
        lexer->mark_end(lexer);
    }

    if (!consumed) {
        return false;
    }

    scanner->command_open = true;
    scanner->continuation_pending = false;

    lexer->result_symbol = is_start ? COMMAND_START : COMMAND_PART;
    return true;
}

/*
 * Tree-sitter external scanner API
 */

void *tree_sitter_mcflow_external_scanner_create(void) {
    Scanner *scanner = calloc(1, sizeof(Scanner));
    return scanner;
}

void tree_sitter_mcflow_external_scanner_destroy(void *payload) {
    free(payload);
}

unsigned tree_sitter_mcflow_external_scanner_serialize(
        void *payload,
        char *buffer) {

    Scanner *scanner = (Scanner *)payload;

    buffer[0] =
            (scanner->command_open ? 1 : 0)
            | (scanner->continuation_pending ? 2 : 0);

    return 1;
}

void tree_sitter_mcflow_external_scanner_deserialize(
        void *payload,
        const char *buffer,
        unsigned length) {

    Scanner *scanner = (Scanner *)payload;

    scanner->command_open = false;
    scanner->continuation_pending = false;

    if (length > 0) {
        uint8_t flags = (uint8_t)buffer[0];

        scanner->command_open = (flags & 1) != 0;
        scanner->continuation_pending = (flags & 2) != 0;
    }
}

bool tree_sitter_mcflow_external_scanner_scan(
        void *payload,
        TSLexer *lexer,
        const bool *valid_symbols) {

    Scanner *scanner = (Scanner *)payload;

    // 失敗したスキャンで永続状態を変更しない
    Scanner next = *scanner;

    if (valid_symbols[TRIVIA]
            && (lexer->lookahead == '#'
                || is_newline(lexer->lookahead)
                || is_horizontal_space(lexer->lookahead)
                || (lexer->lookahead == '\\'
                    && next.command_open
                    && !next.continuation_pending))) {

        if (scan_comment_or_trivia(&next, lexer, valid_symbols)) {
            *scanner = next;
            return true;
        }

        return false;
    }

    // 通常のコマンド文字列
    if (valid_symbols[COMMAND_START] || valid_symbols[COMMAND_PART]) {
        next = *scanner;

        if (scan_command_content(&next, lexer, valid_symbols)) {
            *scanner = next;
            return true;
        }
    }

    return false;
}

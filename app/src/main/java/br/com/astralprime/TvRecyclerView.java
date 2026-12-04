package br.com.astralprime;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;

/**
 * RecyclerView preparado para controle remoto (D-pad):
 * - ao entrar na lista, o foco volta para o último item focado (não salta para um item aleatório);
 * - o foco não "escapa" para cima/baixo no fim da lista nem para a direita no fim da linha
 *   (era o que deixava botões inalcançáveis na versão WebView).
 */
public class TvRecyclerView extends RecyclerView {

    private int lastFocusedPos = 0;
    private boolean blockRight = true;
    private boolean allowUpExit = false;
    private boolean allowVerticalExit = false;

    public TvRecyclerView(@NonNull Context c) { super(c); init(); }
    public TvRecyclerView(@NonNull Context c, @Nullable AttributeSet a) { super(c, a); init(); }
    public TvRecyclerView(@NonNull Context c, @Nullable AttributeSet a, int s) { super(c, a, s); init(); }

    private void init() {
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        setItemAnimator(null);           // sem animações de troca: mais leve em TV Box
        setHasFixedSize(true);
        setItemViewCacheSize(12);
    }

    public void setBlockRight(boolean b) { blockRight = b; }
    /** Permite sair da lista para cima (ex.: episódios → abas de temporada). */
    public void setAllowUpExit(boolean b) { allowUpExit = b; }
    /** Lista horizontal dentro de outra lista: cima/baixo saem para as linhas vizinhas. */
    public void setAllowVerticalExit(boolean b) { allowVerticalExit = b; }
    public int lastFocusedPosition() { return lastFocusedPos; }

    /** Zera a memória de foco (lista recarregada). */
    public void resetFocusMemory() { lastFocusedPos = 0; }
    public void setFocusMemory(int pos) { lastFocusedPos = Math.max(0, pos); }

    @Override
    public void requestChildFocus(View child, View focused) {
        super.requestChildFocus(child, focused);
        int p = getChildAdapterPosition(child);
        if (p != NO_POSITION) lastFocusedPos = p;
    }

    @Override
    public void addFocusables(ArrayList<View> views, int direction, int focusableMode) {
        if (!hasFocus() && getLayoutManager() != null) {
            View v = getLayoutManager().findViewByPosition(lastFocusedPos);
            if (v == null && getChildCount() > 0) v = getChildAt(0);
            if (v != null && v.isFocusable() && v.getVisibility() == VISIBLE) {
                views.add(v);
                return;
            }
        }
        super.addFocusables(views, direction, focusableMode);
    }

    @Override
    public View focusSearch(View focused, int direction) {
        View next = super.focusSearch(focused, direction);
        if (next != null && isDescendant(next)) return next;
        if (direction == FOCUS_UP && allowUpExit && next != null) return next;
        if ((direction == FOCUS_UP || direction == FOCUS_DOWN) && allowVerticalExit) return next;
        if (direction == FOCUS_UP || direction == FOCUS_DOWN) {
            // Ainda há itens por carregar/rolar ou é o fim da lista: mantém o foco aqui.
            return focused;
        }
        if (direction == FOCUS_RIGHT && blockRight) return focused;
        return next;
    }

    private boolean isDescendant(View v) {
        View p = v;
        while (p != null) {
            if (p == this) return true;
            if (!(p.getParent() instanceof View)) return false;
            p = (View) p.getParent();
        }
        return false;
    }

    /** Pede foco no item da posição (rolando até ele se preciso). */
    public void focusPosition(int pos) {
        if (getAdapter() == null || getAdapter().getItemCount() == 0) return;
        final int p = Math.max(0, Math.min(pos, getAdapter().getItemCount() - 1));
        lastFocusedPos = p;
        View v = getLayoutManager() != null ? getLayoutManager().findViewByPosition(p) : null;
        if (v != null) { v.requestFocus(); return; }
        scrollToPosition(p);
        post(() -> {
            View w = getLayoutManager() != null ? getLayoutManager().findViewByPosition(p) : null;
            if (w != null) w.requestFocus(); else requestFocus();
        });
    }
}

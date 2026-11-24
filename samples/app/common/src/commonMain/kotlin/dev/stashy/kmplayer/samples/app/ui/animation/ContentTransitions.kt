package dev.stashy.kmplayer.samples.app.ui.animation

import androidx.compose.animation.*
import androidx.compose.ui.Alignment
import dev.stashy.standard.ui.animation.tweenInstantOut

fun <S> AnimatedContentTransitionScope<S>.iconSwap(): ContentTransform =
    (scaleIn(
        animationSpec = tweenInstantOut(),
        initialScale = 0.5f
    ) + fadeIn(animationSpec = tweenInstantOut())) togetherWith
            (scaleOut(
                animationSpec = tweenInstantOut(),
                targetScale = 0.5f
            ) + fadeOut(animationSpec = tweenInstantOut()))

fun <S> AnimatedContentTransitionScope<S>.contentSwap(): ContentTransform =
    (fadeIn(animationSpec = tweenInstantOut()) + scaleIn(
        animationSpec = tweenInstantOut(),
        initialScale = 0.9f
    )) togetherWith
            (fadeOut(animationSpec = tweenInstantOut()) + scaleOut(
                animationSpec = tweenInstantOut(),
                targetScale = 0.9f
            )) using
            SizeTransform(clip = false)

fun <S> AnimatedContentTransitionScope<S>.verticalExpand(): ContentTransform =
    (fadeIn(animationSpec = tweenInstantOut()) +
            expandVertically(animationSpec = tweenInstantOut(), expandFrom = Alignment.Top, clip = false)) togetherWith
            (fadeOut(animationSpec = tweenInstantOut()) +
                    shrinkVertically(animationSpec = tweenInstantOut(), shrinkTowards = Alignment.Top, clip = false))

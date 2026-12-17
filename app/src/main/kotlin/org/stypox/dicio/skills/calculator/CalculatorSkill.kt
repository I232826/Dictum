package org.stypox.dicio.skills.calculator

import net.objecthunter.exp4j.ExpressionBuilder
import org.dicio.numbers.unit.Number
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.StandardRecognizerSkill
import org.dicio.skill.standard.util.MatchHelper
import org.stypox.dicio.R
import org.stypox.dicio.sentences.Sentences.Calculator
import org.stypox.dicio.sentences.Sentences.CalculatorOperators
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

class CalculatorSkill(
    correspondingSkillInfo: SkillInfo,
    data: StandardRecognizerData<Calculator>,
    private val operatorRecognizerData: StandardRecognizerData<CalculatorOperators>,
) : StandardRecognizerSkill<Calculator>(correspondingSkillInfo, data) {

    private fun getOperation(
        ctx: SkillContext,
        operatorSection: StandardRecognizerData<CalculatorOperators>,
        text: String
    ): CalculatorOperators? {
        val helper = MatchHelper(ctx.parserFormatter, text)
        val (score, result) = operatorSection.score(helper, text)
        return if (score.scoreIn01Range() < 0.3) {
            null
        } else {
            result
        }
    }

    private fun numberToString(decimalFormat: DecimalFormat, number: Number): String {
        return if (number.isDecimal) {
            decimalFormat.format(number.decimalValue())
        } else {
            number.integerValue().toString()
        }
    }

    /**
     * Fork: the number parsers read "zweihundert geteilt durch acht" (or "two hundred divided by
     * eight") as a single fraction, 25, so the result was right but the shown calculation was just
     * "25 =". Division words are therefore split off before numbers are parsed, so that each side
     * is read on its own and the division stays an operation. Adjacent text parts are merged, so
     * that the list keeps alternating between text and numbers like before.
     */
    private fun extractNumbersAndOperators(ctx: SkillContext, text: String): List<Any>? {
        val parserFormatter = ctx.parserFormatter ?: return null
        val chunks = mutableListOf<Pair<Boolean, String>>() // (is division, text)
        for (word in text.split(WHITESPACE).filter { it.isNotEmpty() }) {
            val isDivision = getOperation(ctx, operatorRecognizerData, word) ==
                CalculatorOperators.Division
            val last = chunks.lastOrNull()
            if (last != null && last.first == isDivision) {
                chunks[chunks.size - 1] = Pair(isDivision, last.second + " " + word)
            } else {
                chunks.add(Pair(isDivision, word))
            }
        }

        val result = mutableListOf<Any>()
        for ((isDivision, chunk) in chunks) {
            val parts: List<Any> = if (isDivision) {
                listOf(chunk)
            } else {
                parserFormatter.extractNumber(chunk).parseMixedWithText()
            }
            for (part in parts) {
                val last = result.lastOrNull()
                if (part is String && last is String) {
                    result[result.size - 1] = "$last $part"
                } else if (part !is String || part.isNotBlank()) {
                    result.add(part)
                }
            }
        }
        return result
    }

    override suspend fun generateOutput(ctx: SkillContext, inputData: Calculator): SkillOutput {
        val textWithNumbers: List<Any>? = when (inputData) {
            is Calculator.Calculate -> inputData.calculation
        }?.let { extractNumbersAndOperators(ctx, it) }
        if (textWithNumbers.isNullOrEmpty()
            || (textWithNumbers.size == 1 && textWithNumbers[0] !is Number)) {
            return CalculatorOutput(null, "", "")
        }

        var firstNumber: Number
        var i: Int
        if (textWithNumbers[0] is Number) {
            firstNumber = textWithNumbers[0] as Number
            i = 1
        } else {
            firstNumber = textWithNumbers[1] as Number
            if (getOperation(ctx, operatorRecognizerData, textWithNumbers[0] as String)
                == CalculatorOperators.Subtraction
            ) {
                firstNumber = firstNumber.multiply(-1)
            }
            i = 2
        }

        val decimalFormat = DecimalFormat("#.##", DecimalFormatSymbols(ctx.locale))
        val inputInterpretation = StringBuilder(numberToString(decimalFormat, firstNumber))

        var currentVariableNumber = 0
        val variables: MutableMap<String, Double> = HashMap()
        variables["_0"] = if (firstNumber.isDecimal)
            firstNumber.decimalValue()
        else
            firstNumber.integerValue().toDouble()

        val expressionString = StringBuilder()
        expressionString.append("_").append(currentVariableNumber)
        ++currentVariableNumber
        while (i < textWithNumbers.size) {
            val operation: CalculatorOperators
            if (textWithNumbers[i] is Number) {
                operation = CalculatorOperators.Addition
            } else if (i + 1 < textWithNumbers.size) {
                operation = getOperation(ctx, operatorRecognizerData, textWithNumbers[i] as String)
                    ?: CalculatorOperators.Addition // perform addition by default
                ++i
            } else {
                break
            }
            var number = textWithNumbers[i] as Number
            ++i
            when (operation) {
                CalculatorOperators.Addition -> {
                    val op = if (number.lessThan(0)) "-" else "+"
                    inputInterpretation.append(" $op ")
                    expressionString.append(op)
                    number = if (number.lessThan(0)) number.multiply(-1) else number
                }
                CalculatorOperators.Subtraction -> {
                    inputInterpretation.append(" - ")
                    expressionString.append("-")
                }
                CalculatorOperators.Multiplication -> {
                    inputInterpretation.append(" x ")
                    expressionString.append("*")
                }
                CalculatorOperators.Division -> {
                    inputInterpretation.append(" ÷ ")
                    expressionString.append("/")
                }
                CalculatorOperators.Power -> {
                    inputInterpretation.append(" ^ ")
                    expressionString.append("^")
                }
                CalculatorOperators.SquareRoot -> {
                    // TODO unimplemented, this way of building expressions doesn't allow for unary
                    //  operations
                    inputInterpretation.append(" + ")
                    expressionString.append("+")
                }
            }

            variables["_$currentVariableNumber"] = if (number.isDecimal)
                number.decimalValue()
            else
                number.integerValue().toDouble()

            expressionString.append("_").append(currentVariableNumber)
            ++currentVariableNumber
            inputInterpretation.append(numberToString(decimalFormat, number))
        }
        inputInterpretation.append(" =")

        val result = try {
            ExpressionBuilder(expressionString.toString())
                .variables(variables.keys)
                .build()
                .setVariables(variables)
                .evaluate()
        } catch (e: ArithmeticException) {
            // fork: e.g. "acht durch null" used to crash into the error screen
            return CalculatorOutput(
                result = null,
                spokenResult = "",
                inputInterpretation = inputInterpretation.toString(),
                error = R.string.skill_calculator_division_by_zero,
            )
        }

        return CalculatorOutput(
            result = numberToString(decimalFormat, Number(result)),
            spokenResult = ctx.parserFormatter!!
                .niceNumber(result)
                .get(),
            inputInterpretation = inputInterpretation.toString(),
        )
    }

    companion object {
        private val WHITESPACE = Regex("\\s+")
    }
}

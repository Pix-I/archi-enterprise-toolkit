<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/properties/find-my-properties.json ($questions, a URL) into find-my-properties.xml,
  which the plugin reads at runtime (right-click > Find my properties...):

    <questionnaires>
       <questionnaire name="Application component" types="ApplicationComponent">
          <question n="1" text="Where does the application run?">
             <answer text="In the public cloud" next="2">
                <set key="Hosting" value="Cloud"/>
                <remove key="Framework"/>
             </answer>
          </question>
          <question n="4" text="Who owns it?" property="Owner" next="0"/>
       </questionnaire>
    </questionnaires>

  next is the number of the next question, 0 for the end.

  The JSON file is an array of questionnaires:
    [
      {
        "name": "Application component",               (shown when several apply)
        "description": "...",                          (optional, a note for whoever writes it)
        "elementTypes": "application-component",      (element or relationship types, groups, "any", or an array)
        "questions": [
          { "id": "hosting", "question": "Where does it run?",
            "answers": [ { "answer": "In the cloud", "set": { "Hosting": "Cloud", "Framework": null }, "next": "provider" } ] },
          { "question": "Who owns it?", "property": "Owner", "next": "end" }
        ]
      }
    ]

  A question has answers to choose from, or a "property" to type a value for. "next" (on an
  answer, or on a typed question) is a question id or "end"; without it the next question in
  the list follows (the end after the last one). In "set", null removes the property.
  "$name" and "$documentation" (in "set" or as "property") are the element's or relationship's
  name and documentation; null empties the documentation.
  The questions can't go round in a circle.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="questions" as="xs:string" required="yes"/>

   <xsl:variable name="elements" select="($allElements, 'Grouping', 'Junction')"/>
   <xsl:variable name="relationships" select="('AccessRelationship', 'AggregationRelationship', 'AssignmentRelationship',
         'AssociationRelationship', 'CompositionRelationship', 'FlowRelationship', 'InfluenceRelationship',
         'RealizationRelationship', 'ServingRelationship', 'SpecializationRelationship', 'TriggeringRelationship')"/>

   <!-- application-component -> ApplicationComponent -->
   <xsl:function name="f:pascal" as="xs:string">
      <xsl:param name="raw" as="xs:string"/>
      <xsl:sequence select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
   </xsl:function>

   <!-- One element type, relationship type, group or "any" -->
   <xsl:function name="f:type" as="xs:string*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="raw" select="if ($value instance of xs:string) then normalize-space($value) else ''"/>
      <xsl:variable name="pascal" select="f:pascal($raw)"/>
      <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
      <xsl:choose>
         <xsl:when test="lower-case($raw) = 'any'"><xsl:sequence select="($elements, $relationships)"/></xsl:when>
         <xsl:when test="$pascal = $elements"><xsl:sequence select="$pascal"/></xsl:when>
         <xsl:when test="$pascal = $relationships"><xsl:sequence select="$pascal"/></xsl:when>
         <xsl:when test="$pascal || 'Relationship' = $relationships"><xsl:sequence select="$pascal || 'Relationship'"/></xsl:when>
         <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
         <xsl:otherwise>
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" is not an Archi element or relationship type. Use a name such as application-component or flow-relationship, a group such as $ApplicationElements$, or "any".</xsl:with-param></xsl:call-template>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- A property name, or $name / $documentation (the element's or relationship's own fields) -->
   <xsl:function name="f:key" as="xs:string">
      <xsl:param name="key" as="xs:string"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="k" select="normalize-space($key)"/>
      <xsl:choose>
         <xsl:when test="$k = ''">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> has an empty property name.</xsl:with-param></xsl:call-template>
         </xsl:when>
         <xsl:when test="starts-with($k, '$')">
            <xsl:if test="not(lower-case($k) = ('$name', '$documentation'))">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "<xsl:value-of select="$k"/>" is not known. A name starting with $ is "$name" or "$documentation"; any other text is a property name.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:sequence select="lower-case($k)"/>
         </xsl:when>
         <xsl:otherwise><xsl:sequence select="$k"/></xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- The question number "next" points to: an id, "end" (0), or the following question -->
   <xsl:function name="f:next" as="xs:integer">
      <xsl:param name="next"/>
      <xsl:param name="position" as="xs:integer"/>
      <xsl:param name="ids" as="xs:string*"/>
      <xsl:param name="last" as="xs:integer"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:choose>
         <xsl:when test="empty($next)">
            <xsl:sequence select="if ($position = $last) then 0 else $position + 1"/>
         </xsl:when>
         <xsl:when test="not($next instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "next" must be a question id or "end" (text).</xsl:with-param></xsl:call-template>
         </xsl:when>
         <xsl:when test="lower-case(normalize-space($next)) = 'end'"><xsl:sequence select="0"/></xsl:when>
         <xsl:when test="normalize-space($next) = $ids">
            <xsl:sequence select="index-of($ids, normalize-space($next))[1]"/>
         </xsl:when>
         <xsl:otherwise>
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "next": no question has the id "<xsl:value-of select="$next"/>". Use a question's "id", or "end".</xsl:with-param></xsl:call-template>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- A question that can be reached again from itself: the questions would never end -->
   <xsl:function name="f:loop" as="xs:integer*">
      <xsl:param name="questions" as="element()*"/>
      <xsl:param name="n" as="xs:integer"/>
      <xsl:param name="path" as="xs:integer*"/>
      <xsl:choose>
         <xsl:when test="$n = 0"/>
         <xsl:when test="$n = $path"><xsl:sequence select="($path, $n)"/></xsl:when>
         <xsl:otherwise>
            <xsl:variable name="question" select="$questions[@n = $n]"/>
            <xsl:sequence select="f:firstLoop($questions, distinct-values(($question/@next, $question/answer/@next)) ! xs:integer(.), ($path, $n))"/>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- The first of these next questions that leads into a circle: the path, or nothing -->
   <xsl:function name="f:firstLoop" as="xs:integer*">
      <xsl:param name="questions" as="element()*"/>
      <xsl:param name="nexts" as="xs:integer*"/>
      <xsl:param name="path" as="xs:integer*"/>
      <xsl:if test="exists($nexts)">
         <xsl:variable name="found" select="f:loop($questions, head($nexts), $path)"/>
         <xsl:sequence select="if (exists($found)) then $found else f:firstLoop($questions, tail($nexts), $path)"/>
      </xsl:if>
   </xsl:function>

   <xsl:template match="/">
      <xsl:variable name="config" as="item()?">
         <xsl:try select="cfg:json($questions)">
            <xsl:catch>
               <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-properties.json: the file is not valid JSON: <xsl:value-of select="$err:description"/></xsl:with-param></xsl:call-template>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:if test="not($config instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-properties.json: the file must be an array of questionnaires: [ { "name": ..., "elementTypes": ..., "questions": [ ... ] } ].</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="names" select="for $q in $config?* return if ($q instance of map(*)) then lower-case(normalize-space(string($q?name))) else ''"/>
      <questionnaires>
         <xsl:for-each select="$config?*">
            <xsl:variable name="label" select="'find-my-properties.json: questionnaire ' || position()"/>
            <xsl:if test="not(. instance of map(*)) or not(.?name instance of xs:string) or normalize-space(.?name) = ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/> must be an object with a "name" (text), "elementTypes" and "questions".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="name" select="normalize-space(.?name)"/>
            <xsl:variable name="where" select="'find-my-properties.json: &quot;' || $name || '&quot;'"/>
            <xsl:if test="count($names[. = lower-case($name)]) gt 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-properties.json: two questionnaires are named "<xsl:value-of select="$name"/>" (case ignored).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists(.?description) and not(.?description instance of xs:string)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "description" must be text.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="empty(.?elementTypes) or (.?elementTypes instance of array(*) and array:size(.?elementTypes) = 0)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> needs "elementTypes": the element or relationship types it is for (a name, a group, "any", or an array).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="types" select="distinct-values(for $t in (if (.?elementTypes instance of array(*)) then .?elementTypes?* else .?elementTypes)
                                                   return f:type($t, $where || ' elementTypes'))"/>
            <xsl:if test="not(.?questions instance of array(*)) or array:size(.?questions) = 0">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> needs a non-empty "questions" array.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="list" select="array:flatten(.?questions)"/>
            <xsl:variable name="ids" as="xs:string*" select="for $q in $list return if ($q instance of map(*) and $q?id instance of xs:string) then normalize-space($q?id) else ''"/>
            <xsl:variable name="last" select="count($list)"/>
            <xsl:variable name="questionnaire" as="element()">
               <questionnaire name="{$name}" types="{$types}">
                  <xsl:for-each select="$list">
                     <xsl:variable name="n" select="position()"/>
                     <xsl:variable name="q" select="."/>
                     <xsl:variable name="at" select="$where || ' question ' || $n"/>
                     <xsl:if test="not($q instance of map(*)) or not($q?question instance of xs:string) or normalize-space($q?question) = ''">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$at"/> must be an object with a "question" (text).</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:for-each select="map:keys($q)[not(. = ('id', 'question', 'answers', 'property', 'next'))]">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$at"/>: unknown field "<xsl:value-of select="."/>" (a question has "id", "question", and "answers" or "property" (with an optional "next")).</xsl:with-param></xsl:call-template>
                     </xsl:for-each>
                     <xsl:if test="exists($q?id) and (not($q?id instance of xs:string) or normalize-space($q?id) = '' or lower-case(normalize-space($q?id)) = 'end')">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$at"/> "id" must be text (and not "end").</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:if test="$ids[$n] != '' and count($ids[. = $ids[$n]]) gt 1">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: two questions have the id "<xsl:value-of select="$ids[$n]"/>".</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <xsl:if test="exists($q?answers) = exists($q?property)">
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$at"/> needs either "answers" (to choose from) or "property" (to type its value), not both.</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <question n="{$n}" text="{normalize-space($q?question)}">
                        <xsl:choose>
                           <xsl:when test="exists($q?property)">
                              <xsl:if test="not($q?property instance of xs:string) or normalize-space($q?property) = ''">
                                 <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$at"/> "property" must be a property name (text).</xsl:with-param></xsl:call-template>
                              </xsl:if>
                              <xsl:attribute name="property" select="f:key($q?property, $at || ' &quot;property&quot;')"/>
                              <xsl:attribute name="next" select="f:next($q?next, $n, $ids, $last, $at)"/>
                           </xsl:when>
                           <xsl:otherwise>
                              <xsl:if test="exists($q?next)">
                                 <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$at"/>: "next" goes on each answer, not on a question with answers.</xsl:with-param></xsl:call-template>
                              </xsl:if>
                              <xsl:if test="not($q?answers instance of array(*)) or array:size($q?answers) = 0">
                                 <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$at"/> "answers" must be a non-empty array.</xsl:with-param></xsl:call-template>
                              </xsl:if>
                              <xsl:for-each select="$q?answers?*">
                                 <xsl:variable name="a" select="."/>
                                 <xsl:variable name="atAnswer" select="$at || ' answer ' || position()"/>
                                 <xsl:if test="not($a instance of map(*)) or not($a?answer instance of xs:string) or normalize-space($a?answer) = ''">
                                    <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$atAnswer"/> must be an object with an "answer" (text).</xsl:with-param></xsl:call-template>
                                 </xsl:if>
                                 <xsl:for-each select="map:keys($a)[not(. = ('answer', 'set', 'next'))]">
                                    <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$atAnswer"/>: unknown field "<xsl:value-of select="."/>" (an answer has "answer", "set" and "next").</xsl:with-param></xsl:call-template>
                                 </xsl:for-each>
                                 <xsl:if test="exists($a?set) and not($a?set instance of map(*))">
                                    <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$atAnswer"/> "set" must be an object: { "property": "value" } (null removes the property).</xsl:with-param></xsl:call-template>
                                 </xsl:if>
                                 <answer text="{normalize-space($a?answer)}" next="{f:next($a?next, $n, $ids, $last, $atAnswer)}">
                                    <xsl:for-each select="if (exists($a?set)) then map:keys($a?set) else ()">
                                       <xsl:variable name="value" select="$a?set(current())"/>
                                       <xsl:variable name="key" select="f:key(., $atAnswer || ' &quot;set&quot;')"/>
                                       <xsl:choose>
                                          <xsl:when test="empty($value) and $key = '$name'">
                                             <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$atAnswer"/> "set": "$name" can't be null (an element always has a name); use "" to empty it.</xsl:with-param></xsl:call-template>
                                          </xsl:when>
                                          <xsl:when test="empty($value)"><remove key="{$key}"/></xsl:when>
                                          <xsl:when test="$value instance of xs:string"><set key="{$key}" value="{$value}"/></xsl:when>
                                          <xsl:otherwise>
                                             <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$atAnswer"/> "set": the value of "<xsl:value-of select="."/>" must be text (or null to remove it).</xsl:with-param></xsl:call-template>
                                          </xsl:otherwise>
                                       </xsl:choose>
                                    </xsl:for-each>
                                 </answer>
                              </xsl:for-each>
                           </xsl:otherwise>
                        </xsl:choose>
                     </question>
                  </xsl:for-each>
               </questionnaire>
            </xsl:variable>
            <xsl:variable name="loop" select="f:loop($questionnaire/question, 1, ())"/>
            <xsl:if test="exists($loop)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: the questions go round in a circle (question <xsl:value-of select="$loop[last()]"/> leads back to itself: <xsl:value-of select="subsequence($loop, index-of($loop, $loop[last()])[1])" separator=" → "/>), so they would never end.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:sequence select="$questionnaire"/>
         </xsl:for-each>
      </questionnaires>
   </xsl:template>
</xsl:stylesheet>

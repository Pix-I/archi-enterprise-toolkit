<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/patterns/patterns.json ($config, a URL) into patterns.xml, which the plugin
  reads at runtime, and copies the patterns model it names into the jar as
  patterns.archimate ($out, the URL of that copy):

    <patterns>
       <pattern kind="technical" name="Phone to back-end" view="id-..." source="ApplicationComponent" target="ApplicationComponent"/>
       <application-pattern name="Records retention" view="id-...">Keeps records for the period ...</application-pattern>
       <stack name="Java anonymous" view="id-..." source="ApplicationComponent">
          <match key="technology-stack" value="java"/>
       </stack>
       <viewTemplate name="Technical frame" view="id-..." diagramType="Technical Architecture Diagram"/>
    </patterns>

  and writes the model's validation rules (views and groupings with template = rule, see
  rules.xsl) into rules.json ($rulesOut).

  The JSON file:
    { "archimate.model": "patterns.archimate" }

  "archimate.model" is an Archi model (.archimate), relative to the JSON file's folder
  (or absolute). Each ArchiMate view in it with a "template" property is a template, named
  after the view: "technical-pattern", "application-pattern", "technology-stack", "view" or
  "rule". A view without the property takes the one of the nearest folder holding it that has
  it (unless it holds template groupings), written onto the view in the plugin's copy; one
  without either is skipped (the build names it). "pattern" (what technical
  patterns were before 1.144.0) is still read as "technical-pattern": the build migrates the
  model's "pattern" values first (pom.xml, execution migrate-pattern-kinds).
  An application pattern is written with its documentation as text (Suggest application
  patterns matches services against its name and documentation); it has no other rule.
  On a technical pattern view, one element
  must be named {source} and one {target}: they stand for the two ends of the relationship
  the pattern is applied to. A pattern with several targets names them {target1}, {target2}...
  instead (at least two, each once): it is written with <target key="target1" type="..."/>...,
  its rules for one target with end="target1"... {source} may be drawn several times (each
  figure with its own label); a target only once. The source can be named after the
  application the template is linked to, {CRM} (an appName or shortAppName of the applications
  CSV; the older {source="CRM"} is still read): it is still the source, and the template is written
  with application="CRM" (right-click an application component > Linked patterns... lists the
  templates linked to it). On a technology-stack view (or grouping), one element is named
  {source} and none {target}; the matching rules are the view's (or grouping's) own
  properties besides "template" ({source}'s properties are copied onto the element it is
  applied to, not rules): "elementType" (a comma-separated list of
  element types, default {source}'s type) and any other key = the value an element must
  have. Written as <stack ... types="ApplicationComponent Node"><match key value/></stack>. A view template ("view") has a "diagramType" property, a diagram type
  of diagram-types.json ($diagramTypesFile), at most one per diagram type, and no {source}
  or {target}: Generate copies its figures onto every view of that type it generates.
  View names must be unique (case ignored).

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="config" as="xs:string" required="yes"/>
   <xsl:param name="out" as="xs:string" required="yes"/>
   <xsl:param name="diagramTypesFile" as="xs:string" required="yes"/>
   <!-- Where rules.json goes (a URL): the validation rules of the model -->
   <xsl:param name="rulesOut" as="xs:string" required="yes"/>
   <!-- applications.xml (a URL), written before from the applications CSV: a template element
        named {<application>} (an appName or shortAppName of it) is the template's {source} -->
   <xsl:param name="applicationsFile" as="xs:string" select="''"/>
   <xsl:variable name="applicationNames" as="xs:string*"
         select="if ($applicationsFile != '' and doc-available($applicationsFile))
                 then distinct-values(for $a in doc($applicationsFile)//*:application, $n in ($a/@name, $a/@shortName)[normalize-space(.) != '']
                      return lower-case(normalize-space($n)))
                 else ()"/>

   <xsl:include href="diagram-types-common.xsl"/>
   <!-- The validation rules (template = rule), written to rules.json ($rulesOut); it includes
        types-common.xsl, whose archi-elements.xsl gives $allElements for elementType -->
   <xsl:include href="rules.xsl"/>
   <xsl:variable name="diagramTypes" select="f:diagramTypes($diagramTypesFile)"/>
   <!-- a template's "status", in order: invalid and new ones are not built -->
   <xsl:variable name="templateStatuses" select="('invalid', 'new', 'ready for review', 'validated', 'published')"/>

   <xsl:template match="/">
      <xsl:variable name="json" as="item()?">
         <xsl:try select="cfg:json($config)">
            <xsl:catch>
               <xsl:call-template name="config-error"><xsl:with-param name="text">patterns.json: the file is not valid JSON: <xsl:value-of select="$err:description"/></xsl:with-param></xsl:call-template>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:if test="not($json instance of map(*)) or not($json?('archimate.model') instance of xs:string)
                    or normalize-space($json?('archimate.model')) = ''">
         <xsl:call-template name="config-error"><xsl:with-param name="text">patterns.json: the file must be an object with "archimate.model": the patterns model (.archimate), relative to config/model/patterns/.</xsl:with-param></xsl:call-template>
      </xsl:if>

      <xsl:variable name="file" select="normalize-space($json?('archimate.model'))"/>
      <!-- a relative path is resolved against the JSON file's folder; spaces and other characters are encoded -->
      <xsl:variable name="parts" select="tokenize(replace($file, '\\', '/'), '/')"/>
      <!-- a Windows drive (C:) is kept as it is: encoded, it would become C%3A -->
      <xsl:variable name="relative" select="string-join(for $i in 1 to count($parts) return
            if ($i = 1 and matches($parts[1], '^[A-Za-z]:$')) then $parts[1] else encode-for-uri($parts[$i]), '/')"/>
      <xsl:variable name="url" select="if (matches($file, '^(/|[A-Za-z]:[\\/])')) then 'file:' || (if (starts-with($file, '/')) then '' else '/') || $relative else resolve-uri($relative, $config)"/>
      <xsl:variable name="label" select="'model/patterns/' || $file"/>

      <!-- a file that can't be read as XML: missing, or not plain XML (Archi saves a model holding
           images as a compressed archive). The folder's listing tells which, without parsing it. -->
      <xsl:variable name="path" select="replace(replace($url, '^file:/*', if (matches($url, '^file:/*[A-Za-z]:')) then '' else '/'), '%20', ' ')"/>
      <xsl:choose>
      <xsl:when test="not(doc-available($url))">
         <xsl:variable name="folder" select="replace($url, '/[^/]*$', '/')"/>
         <xsl:variable name="name" select="replace(tokenize($url, '/')[last()], '%20', ' ')"/>
         <xsl:variable name="listed" as="xs:string*">
            <xsl:try select="for $u in uri-collection($folder) return replace(tokenize(string($u), '/')[last()], '%20', ' ')">
               <xsl:catch select="()"/>
            </xsl:try>
         </xsl:variable>
         <xsl:choose>
            <xsl:when test="$listed = $name">
               <!-- not an error: the plugin is built without patterns, technology stacks and view templates -->
               <xsl:call-template name="config-warning"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the file at <xsl:value-of select="$path"/> exists but can't be read as a plain XML Archi model, so the plugin is built without patterns, technology stacks and view templates. Archi saves a model holding images as a compressed archive: open the patterns model in Archi, right-click it and run "Remove images from project..." from the Archi Toolbox menu, save it and build again. Otherwise it may be locked by another program, or a OneDrive file kept online only.</xsl:with-param></xsl:call-template>
               <patterns/>
               <xsl:result-document href="{$rulesOut}" method="text" encoding="UTF-8">
                  <xsl:value-of select="f:rulesJson(())"/>
               </xsl:result-document>
            </xsl:when>
            <xsl:otherwise>
               <xsl:variable name="near" select="$listed[starts-with(lower-case(.), lower-case(replace($name, '\.[^.]*$', '')))]"/>
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: there is no file at <xsl:value-of select="$path"/> (patterns.json's "archimate.model" is "<xsl:value-of select="$file"/>", relative to the folder of patterns.json).<xsl:if test="exists($near)"> That folder has <xsl:value-of select="for $n in $near return '&quot;' || $n || '&quot;'" separator=", "/>: Windows may hide the real extension; rename the file or change "archimate.model".</xsl:if></xsl:with-param></xsl:call-template>
            </xsl:otherwise>
         </xsl:choose>
      </xsl:when>
      <xsl:otherwise>
         <xsl:call-template name="read-model">
            <xsl:with-param name="url" select="$url"/>
            <xsl:with-param name="label" select="$label"/>
         </xsl:call-template>
      </xsl:otherwise>
      </xsl:choose>
   </xsl:template>

   <!-- The patterns model at $url (plain XML): patterns.xml's list, and the cleaned copy written to $out -->
   <xsl:template name="read-model">
      <xsl:param name="url" as="xs:string"/>
      <xsl:param name="label" as="xs:string"/>
      <xsl:variable name="raw" as="document-node()?" select="doc($url)"/>
      <xsl:if test="not($raw/*:model)">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the file is not an Archi model.</xsl:with-param></xsl:call-template>
      </xsl:if>

      <!-- unresolved references (an id nothing in the model has, e.g. left by a hand edit or a
           merge): what holds one is left out of the copy in the plugin, with a note; the
           model file itself is not changed -->
      <xsl:variable name="gone" select="f:gone($raw, ())"/>
      <xsl:for-each select="$raw//*[@id = $gone]">
         <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$label"/>: <xsl:value-of select="f:describe(.) || ' ' || f:missing(., $gone)"/>: left out of the plugin's copy. Open the model in Archi to fix it there too.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:for-each select="$raw//*[not(@id = $gone)][not(ancestor::*/@id = $gone)]/(@targetConnections | @profiles)[some $t in tokenize(.) satisfies not($t = $raw//@id) or $t = $gone]">
         <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$label"/>: <xsl:value-of select="f:describe(..)"/> lists <xsl:value-of select="for $t in tokenize(.) return $t[not(. = $raw//@id) or . = $gone]" separator=", "/> in its <xsl:value-of select="local-name()"/>, which the model doesn't have: removed from the plugin's copy.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:variable name="cleaned" as="document-node()">
         <xsl:document>
            <xsl:apply-templates select="$raw/node()" mode="clean">
               <xsl:with-param name="gone" select="$gone" tunnel="yes"/>
               <xsl:with-param name="ids" select="$raw//@id/string()" tunnel="yes"/>
            </xsl:apply-templates>
         </xsl:document>
      </xsl:variable>

      <!-- a folder's "template" property is the template of the views inside it (in its
           subfolders too: the nearest folder with one counts) that have none of their own and
           hold no template grouping; the plugin's copy gets it on each such view -->
      <xsl:variable name="cleanedGroupings" select="$cleaned//element[@xsi:type = 'archimate:Grouping'][property[lower-case(normalize-space(@key)) = 'template']]/@id"/>
      <xsl:for-each select="$cleaned//folder[property[lower-case(normalize-space(@key)) = 'template']]">
         <xsl:variable name="folderName" select="normalize-space(@name)"/>
         <xsl:variable name="values" select="property[lower-case(normalize-space(@key)) = 'template']"/>
         <xsl:variable name="value" select="lower-case(normalize-space($values[1]/@value))"/>
         <xsl:variable name="folder" select="."/>
         <xsl:variable name="inheriting" select=".//element[@xsi:type = 'archimate:ArchimateDiagramModel']
               [ancestor::folder[property[lower-case(normalize-space(@key)) = 'template']][1] is $folder]
               [not(.//child/@archimateElement = $cleanedGroupings)]
               [not(property[lower-case(normalize-space(@key)) = 'template'])
                or property[lower-case(normalize-space(@key)) = 'template'][1]/lower-case(normalize-space(@value)) = $value]"/>
         <xsl:choose>
            <xsl:when test="not(f:validFolder($folder))">
               <xsl:call-template name="config-warning"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the folder "<xsl:value-of select="$folderName"/>" has <xsl:value-of select="if (count($values) != 1) then count($values) || ' &quot;template&quot; properties' else 'template = &quot;' || normalize-space($values[1]/@value) || '&quot;'"/>, which is not one of "technical-pattern", "application-pattern", "technology-stack", "view" or "rule": the views inside it without their own template are skipped<xsl:value-of select="if (exists($inheriting)) then ' (' || string-join(for $v in $inheriting return '&quot;' || normalize-space($v/@name) || '&quot;', ', ') || ')' else ''"/>. In Archi: select the folder, Properties tab, Properties.</xsl:with-param></xsl:call-template>
            </xsl:when>
            <xsl:otherwise>
         <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the folder "<xsl:value-of select="$folderName"/>" gives template = <xsl:value-of select="$value"/><xsl:value-of select="let $others := distinct-values($folder/property[not(lower-case(normalize-space(@key)) = ('template', 'status'))]/normalize-space(@key)[. != '']) return if (exists($others)) then ' (and its propert' || (if (count($others) = 1) then 'y ' else 'ies ') || string-join($others, ', ') || ')' else ''"/> to <xsl:value-of select="count($inheriting)"/> view<xsl:value-of select="if (count($inheriting) = 1) then '' else 's'"/> inside it<xsl:value-of select="if (exists($inheriting)) then ': ' || string-join(for $v in $inheriting return '&quot;' || normalize-space($v/@name) || '&quot;', ', ') else ''"/>.</xsl:with-param></xsl:call-template>
            </xsl:otherwise>
         </xsl:choose>
      </xsl:for-each>
      <xsl:variable name="model" as="document-node()">
         <xsl:document>
            <xsl:apply-templates select="$cleaned/node()" mode="inherit">
               <xsl:with-param name="groupings" select="$cleanedGroupings" tunnel="yes"/>
            </xsl:apply-templates>
         </xsl:document>
      </xsl:variable>

      <xsl:variable name="allViews" select="$model//element[@xsi:type = 'archimate:ArchimateDiagramModel']"/>
      <xsl:if test="empty($allViews)">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the model has no views. Each view with a "template" property is a template, named after it.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <!-- the templates: a view with a "template" property, or, on a view holding Grouping
           elements with a "template" property, each of those groupings (the view itself
           then doesn't count). Views and groupings without the property are skipped. -->
      <xsl:variable name="templateGroupings" select="$model//element[@xsi:type = 'archimate:Grouping'][property[lower-case(normalize-space(@key)) = 'template']]"/>
      <xsl:variable name="found" as="element()*">
         <xsl:for-each select="$allViews">
            <xsl:variable name="view" select="."/>
            <xsl:variable name="viewName" select="normalize-space(@name)"/>
            <xsl:variable name="figures" select=".//child[@archimateElement = $templateGroupings/@id]"/>
            <!-- the outermost ones: a template grouping inside another is part of it -->
            <xsl:variable name="outer" select="$figures[not(ancestor::child intersect $figures)]"/>
            <xsl:choose>
               <xsl:when test="exists($outer)">
                  <xsl:if test="property[lower-case(normalize-space(@key)) = 'template']">
                     <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the view "<xsl:value-of select="$viewName"/>" holds template groupings: its own "template" property is ignored.</xsl:with-param></xsl:call-template>
                  </xsl:if>
                  <xsl:for-each select=".//child[@archimateElement = $model//element[@xsi:type = 'archimate:Grouping']/@id]
                        [not(@archimateElement = $templateGroupings/@id)][not(ancestor::child intersect $outer)]">
                     <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the grouping "<xsl:value-of select="normalize-space($model//element[@id = current()/@archimateElement]/@name)"/>" on the view "<xsl:value-of select="$viewName"/>" has no "template" property: skipped.</xsl:with-param></xsl:call-template>
                  </xsl:for-each>
                  <xsl:for-each select="$outer">
                     <xsl:variable name="grouping" select="$model//element[@id = current()/@archimateElement]"/>
                     <xsl:call-template name="template">
                        <xsl:with-param name="root" select="."/>
                        <xsl:with-param name="name" select="normalize-space($grouping/@name)"/>
                        <xsl:with-param name="owner" select="$grouping"/>
                        <xsl:with-param name="view" select="$view"/>
                        <xsl:with-param name="scope" select="string(@id)"/>
                        <xsl:with-param name="where" select="$label || ': the grouping &quot;' || normalize-space($grouping/@name) || '&quot; on the view &quot;' || $viewName || '&quot;'"/>
                     </xsl:call-template>
                  </xsl:for-each>
               </xsl:when>
               <xsl:when test="property[lower-case(normalize-space(@key)) = 'template']">
                  <xsl:call-template name="template">
                     <xsl:with-param name="root" select="."/>
                     <xsl:with-param name="name" select="$viewName"/>
                     <xsl:with-param name="owner" select="."/>
                     <xsl:with-param name="view" select="$view"/>
                     <xsl:with-param name="scope" select="''"/>
                     <xsl:with-param name="where" select="$label || ': the view &quot;' || $viewName || '&quot;'"/>
                  </xsl:call-template>
               </xsl:when>
               <xsl:otherwise>
                  <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$label"/>: the view "<xsl:value-of select="$viewName"/>" has no "template" property: skipped.</xsl:with-param></xsl:call-template>
               </xsl:otherwise>
            </xsl:choose>
         </xsl:for-each>
      </xsl:variable>
      <xsl:for-each select="$found">
         <xsl:variable name="name" select="lower-case(@name)"/>
         <xsl:if test="count($found[lower-case(@name) = $name]) > 1 and . is $found[lower-case(@name) = $name][1]">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$label"/>: several templates are named "<xsl:value-of select="@name"/>" (case ignored). Each template is named after its view or grouping, so the names must differ.</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <patterns>
         <xsl:copy-of select="$found[not(self::rule)]"/>
      </patterns>

      <!-- the validation rules, for the plugin and for whoever wants to read them -->
      <xsl:variable name="rules" select="$found[self::rule]"/>
      <xsl:call-template name="config-note"><xsl:with-param name="text">rules.json: <xsl:value-of select="count($rules)"/> validation rule<xsl:value-of select="if (count($rules) = 1) then '' else 's'"/> (<xsl:value-of select="count($rules[@active = 'true'])"/> active) from <xsl:value-of select="$label"/>.</xsl:with-param></xsl:call-template>
      <xsl:result-document href="{$rulesOut}" method="text" encoding="UTF-8">
         <xsl:value-of select="f:rulesJson($rules)"/>
      </xsl:result-document>

      <xsl:result-document href="{$out}" method="xml" encoding="UTF-8" indent="no">
         <xsl:copy-of select="$model"/>
      </xsl:result-document>
   </xsl:template>
   <!-- The ids of what refers to an id the model doesn't have (or to something left out),
        until nothing more goes: relationships (source, target), figures (archimateElement, and
        what they hold), view references (model) and connections (archimateRelationship,
        source, target). -->
   <xsl:variable name="relationshipNames" select="('AccessRelationship', 'AggregationRelationship', 'AssignmentRelationship',
         'AssociationRelationship', 'CompositionRelationship', 'FlowRelationship', 'InfluenceRelationship',
         'RealizationRelationship', 'ServingRelationship', 'SpecializationRelationship', 'TriggeringRelationship')"/>

   <!-- The application a name {<application>} gives, when it is one of the applications CSV
        (its appName or shortAppName, case and extra spaces ignored), else '' -->
   <xsl:function name="f:applicationInBraces" as="xs:string">
      <xsl:param name="name"/>
      <xsl:variable name="n" select="normalize-space(string($name))"/>
      <xsl:variable name="inside" select="if (matches($n, '^\{[^{}]+\}$')) then normalize-space(substring($n, 2, string-length($n) - 2)) else ''"/>
      <xsl:sequence select="if ($inside != '' and not(matches($n, '^\{target[0-9]*\}$')) and lower-case($inside) = $applicationNames) then $inside else ''"/>
   </xsl:function>

   <!-- Whether a template element's name is {source}, or {<application>} (an application of the
        CSV), or the older {source="<application>"} (also with ' quotes, or none) -->
   <xsl:function name="f:isSource" as="xs:boolean">
      <xsl:param name="name"/>
      <xsl:sequence select="matches(normalize-space(string($name)), '^\{source(\s*=\s*(&quot;[^&quot;]*&quot;|''[^'']*''|[^&quot;''}]*))?\}$')
                            or f:applicationInBraces($name) != ''"/>
   </xsl:function>

   <!-- The application {<application>} (or {source="<application>"}) names (spaces collapsed), or '' -->
   <xsl:function name="f:linkedApplication" as="xs:string">
      <xsl:param name="name"/>
      <xsl:variable name="n" select="normalize-space(string($name))"/>
      <xsl:sequence select="if (matches($n, '^\{source\s*=')) then normalize-space(replace($n, '^\{source\s*=\s*[&quot;'']?(.*?)[&quot;'']?\}$', '$1'))
                            else f:applicationInBraces($n)"/>
   </xsl:function>

   <xsl:function name="f:gone" as="xs:string*">
      <xsl:param name="doc" as="document-node()"/>
      <xsl:param name="gone" as="xs:string*"/>
      <xsl:variable name="present" select="$doc//@id[not(. = $gone)]/string()"/>
      <xsl:variable name="bad" select="$doc//*[@id][not(@id = $gone)]
            [(@source, @target, @archimateElement, @archimateRelationship, self::child/@model)[not(. = $present)]
             or ancestor::*[@id = $gone][self::child]]/@id/string()"/>
      <xsl:sequence select="if(empty($bad)) then $gone else f:gone($doc, ($gone, $bad))"/>
   </xsl:function>

   <!-- What a node is, for a note: its kind, its name and the view it is on. -->
   <xsl:function name="f:describe" as="xs:string">
      <xsl:param name="node" as="element()"/>
      <xsl:variable name="kind" select="if($node/@xsi:type) then substring-after($node/@xsi:type, ':') else local-name($node)"/>
      <xsl:variable name="named" select="if(normalize-space($node/@name)) then ' &quot;' || normalize-space($node/@name) || '&quot;' else ''"/>
      <xsl:variable name="view" select="$node/ancestor::element[@xsi:type = 'archimate:ArchimateDiagramModel'][1]"/>
      <xsl:sequence select="'the ' || $kind || $named || ' (' || $node/@id || ')'
            || (if($view) then ' on the view &quot;' || normalize-space($view/@name) || '&quot;' else '')"/>
   </xsl:function>

   <!-- The references of a node that don't resolve, for a note. -->
   <xsl:function name="f:missing" as="xs:string">
      <xsl:param name="node" as="element()"/>
      <xsl:param name="gone" as="xs:string*"/>
      <xsl:variable name="ids" select="root($node)//@id[not(. = $gone)]/string()"/>
      <xsl:variable name="refs" select="($node/@source, $node/@target, $node/@archimateElement, $node/@archimateRelationship, $node[self::child]/@model)[not(. = $ids)]"/>
      <xsl:sequence select="if(exists($refs)) then 'refers to ' || string-join(for $r in $refs return local-name($r) || ' ' || $r
                  || (if($r = root($node)//@id) then ' (left out itself)' else ' (not in the model)'), ', ')
            else 'is inside a figure left out'"/>
   </xsl:function>

   <xsl:mode name="clean" on-no-match="shallow-copy"/>

   <!-- A view without a "template" property, holding no template grouping, inside a folder with
        one: the nearest such folder's property is copied onto it (first, before its others). -->
   <xsl:mode name="inherit" on-no-match="shallow-copy"/>

   <!-- Whether a folder's "template" property can be given to its views: one, of a known kind. -->
   <xsl:function name="f:validFolder" as="xs:boolean">
      <xsl:param name="folder" as="element()"/>
      <xsl:variable name="values" select="$folder/property[lower-case(normalize-space(@key)) = 'template']"/>
      <xsl:sequence select="count($values) = 1 and lower-case(normalize-space($values/@value)) = ('technical-pattern', 'application-pattern', 'technology-stack', 'view', 'rule', 'pattern')"/>
   </xsl:function>
   <!-- The properties a view or folder takes from the folders holding it: those of each folder
        from its own up to the nearest one with a "template" property (that one included), the
        nearest folder's value winning for a key; nothing when no folder above has a template, or
        when that folder's template is not valid. Keys in lower case, values as written. -->
   <xsl:function name="f:inherited" as="map(xs:string, element())">
      <xsl:param name="node" as="element()"/>
      <xsl:variable name="from" select="$node/ancestor::folder[property[lower-case(normalize-space(@key)) = 'template']][1]"/>
      <xsl:choose>
         <xsl:when test="empty($from) or not(f:validFolder($from))">
            <xsl:sequence select="map { }"/>
         </xsl:when>
         <xsl:otherwise>
            <!-- nearest first: the folders between the node and $from, then $from -->
            <xsl:variable name="chain" select="reverse($node/ancestor::folder[exists(ancestor-or-self::folder intersect $from)])"/>
            <xsl:sequence select="map:merge(for $f in $chain, $p in $f/property[normalize-space(@key) != '' and lower-case(normalize-space(@key)) != 'status']
                  return map { lower-case(normalize-space($p/@key)) : $p }, map { 'duplicates': 'use-first' })"/>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- Whether the view takes its folders' properties: it holds no template grouping, and has no
        "template" property of its own or the same one as its folders. -->
   <xsl:function name="f:inherits" as="xs:boolean">
      <xsl:param name="view" as="element()"/>
      <xsl:param name="groupings" as="item()*"/>
      <xsl:variable name="inherited" select="f:inherited($view)"/>
      <xsl:variable name="own" select="$view/property[lower-case(normalize-space(@key)) = 'template'][1]/lower-case(normalize-space(@value))"/>
      <xsl:sequence select="map:contains($inherited, 'template') and not($view//child/@archimateElement = $groupings)
            and (empty($own) or $own = lower-case(normalize-space($inherited('template')/@value)))"/>
   </xsl:function>

   <!-- A view taking its folders' properties: each one it doesn't have (key case ignored) is added
        after its own, in the plugin's copy. -->
   <xsl:template match="element[@xsi:type = 'archimate:ArchimateDiagramModel'][ancestor::folder[property[lower-case(normalize-space(@key)) = 'template']]]" mode="inherit">
      <xsl:param name="groupings" tunnel="yes"/>
      <xsl:choose>
         <xsl:when test="f:inherits(., $groupings)">
            <xsl:variable name="inherited" select="f:inherited(.)"/>
            <xsl:variable name="ownKeys" select="property/lower-case(normalize-space(@key))"/>
            <xsl:copy>
               <xsl:apply-templates select="@*" mode="inherit"/>
               <!-- as Archi writes a view: its documentation, its properties, then its figures -->
               <xsl:apply-templates select="node()[not(self::child or self::sourceConnection)]" mode="inherit"/>
               <!-- template first, then the others in the folders' order -->
               <xsl:for-each select="(map:keys($inherited)[. = 'template'], sort(map:keys($inherited)[. != 'template'], (), function($k) { count($inherited($k)/preceding::*) }))[not(. = $ownKeys)]">
                  <property key="{normalize-space($inherited(current())/@key)}" value="{$inherited(current())/@value}"/>
               </xsl:for-each>
               <xsl:apply-templates select="node()[self::child or self::sourceConnection]" mode="inherit"/>
            </xsl:copy>
         </xsl:when>
         <xsl:otherwise>
            <xsl:next-match/>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:template>
   <xsl:template match="*[@id]" mode="clean">
      <xsl:param name="gone" tunnel="yes"/>
      <xsl:if test="not(@id = $gone)">
         <xsl:next-match/>
      </xsl:if>
   </xsl:template>
   <xsl:template match="@targetConnections | @profiles" mode="clean">
      <xsl:param name="gone" tunnel="yes"/>
      <xsl:param name="ids" tunnel="yes"/>
      <xsl:variable name="kept" select="tokenize(.)[. = $ids and not(. = $gone)]"/>
      <xsl:if test="exists($kept)">
         <xsl:attribute name="{name()}" select="string-join($kept, ' ')"/>
      </xsl:if>
   </xsl:template>

   <!-- One template. root: the view, or the grouping's figure, whose contents make it.
        owner: what has the "template" property (the view, or the Grouping element). A template
        with a mistake (something missing, such as its {source} or a technology stack's matching
        rules, or a wrong value) doesn't stop the build: it is left out of the plugin, with a
        warning saying why. -->
   <xsl:template name="template">
      <xsl:param name="root" as="element()"/>
      <xsl:param name="name" as="xs:string"/>
      <xsl:param name="owner" as="element()"/>
      <xsl:param name="view" as="element()"/>
      <xsl:param name="scope" as="xs:string"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="kind" select="lower-case(normalize-space($owner/property[lower-case(normalize-space(@key)) = 'template'][1]/@value))"/>
      <!-- its status (the "status" property, never a matching rule): invalid and new templates
           stay out of the plugin; no status counts as published (templates made before statuses) -->
      <xsl:variable name="statuses" select="$owner/property[lower-case(normalize-space(@key)) = 'status']"/>
      <xsl:variable name="status" select="lower-case(normalize-space($statuses[1]/@value))"/>
      <xsl:choose>
         <xsl:when test="count($statuses) gt 1 or (exists($statuses) and not($status = $templateStatuses))">
            <xsl:call-template name="config-warning"><xsl:with-param name="text"><xsl:value-of select="$where"/> is skipped: its "status" must be one of <xsl:value-of select="for $s in $templateStatuses return '&quot;' || $s || '&quot;'" separator=", "/>; it has <xsl:value-of select="string-join(for $s in $statuses return '&quot;' || normalize-space($s/@value) || '&quot;', ', ')"/>.</xsl:with-param></xsl:call-template>
         </xsl:when>
         <xsl:when test="$status = ('invalid', 'new')">
            <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$where"/> is left out: its status is "<xsl:value-of select="$status"/>" (only ready for review, validated and published templates are built).</xsl:with-param></xsl:call-template>
         </xsl:when>
         <xsl:otherwise>
      <xsl:try>
         <xsl:variable name="built" as="document-node()">
            <xsl:document>
               <xsl:call-template name="template-checked">
                  <xsl:with-param name="root" select="$root"/>
                  <xsl:with-param name="name" select="$name"/>
                  <xsl:with-param name="owner" select="$owner"/>
                  <xsl:with-param name="view" select="$view"/>
                  <xsl:with-param name="scope" select="$scope"/>
                  <xsl:with-param name="where" select="$where"/>
                  <xsl:with-param name="soft" select="true()" tunnel="yes"/>
               </xsl:call-template>
            </xsl:document>
         </xsl:variable>
         <xsl:sequence select="$built/node()"/>
         <xsl:catch errors="tk:ConfigurationError" xmlns:tk="urn:pixlabs:archi-enterprise-toolkit">
            <xsl:call-template name="config-warning"><xsl:with-param name="text"><xsl:value-of select="replace($err:description, '^Configuration error: ', '')"/><xsl:value-of select="if ($kind = 'rule') then ' This rule is skipped: Validate won''t check it until it is fixed.' else ' This template is skipped: it is left out of the plugin until it is fixed.'"/> (Rules &amp; patterns > Manage patterns..., shown with Admin ticked in Preferences > Release, can mark it invalid.)</xsl:with-param></xsl:call-template>
         </xsl:catch>
      </xsl:try>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:template>

   <xsl:template name="template-checked">
      <xsl:param name="root" as="element()"/>
      <xsl:param name="name" as="xs:string"/>
      <xsl:param name="owner" as="element()"/>
      <xsl:param name="view" as="element()"/>
      <xsl:param name="scope" as="xs:string"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="model" select="root($root)"/>
      <xsl:if test="$name = ''">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: a template needs a name (the view's or the grouping's).</xsl:with-param></xsl:call-template>
      </xsl:if>
      <!-- the elements drawn in it -->
      <xsl:variable name="drawn" select="for $id in distinct-values($root//child/@archimateElement) return $model//element[@id = $id]"/>
      <!-- {source}, or {CRM} (an application of the CSV): the source, linked to the application component CRM -->
      <xsl:variable name="sources" select="$drawn[f:isSource(@name)]"/>
      <xsl:variable name="application" select="f:linkedApplication(($sources/@name)[1])"/>
      <!-- the targets: {target}, or {target1}, {target2}... (a technical pattern with several targets) -->
      <xsl:variable name="targets" select="$drawn[matches(normalize-space(@name), '^\{target([1-9][0-9]*)?\}$')]"/>
      <xsl:variable name="templates" select="$owner/property[lower-case(normalize-space(@key)) = 'template']"/>
      <xsl:variable name="template" select="lower-case(normalize-space($templates[1]/@value))"/>
      <xsl:variable name="allowed" select="if ($scope = '') then ('technical-pattern', 'application-pattern', 'technology-stack', 'view', 'rule') else ('technical-pattern', 'application-pattern', 'technology-stack', 'rule')"/>
      <xsl:if test="$template = 'pattern'">
         <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$where"/> still has template = pattern: read as technical-pattern. Change it in the patterns model (the build does it when it can write the file).</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:choose>
         <!-- not a valid template (an unknown kind, or the property twice): left out, with a warning -->
         <xsl:when test="count($templates) != 1 or not($template = ($allowed, 'pattern'))">
            <xsl:call-template name="config-warning"><xsl:with-param name="text"><xsl:value-of select="$where"/> is skipped: it needs one "template" property, <xsl:value-of select="for $a in $allowed return '&quot;' || $a || '&quot;'" separator=" or "/>, and has <xsl:value-of select="if (count($templates) != 1) then count($templates) || ' (' || string-join(for $t in $templates return '&quot;' || normalize-space($t/@value) || '&quot;', ', ') || ')' else 'template = &quot;' || normalize-space($templates[1]/@value) || '&quot;'"/> (in Archi: select it, Properties tab, Properties). Fix the value, or remove the property to skip it without this warning.</xsl:with-param></xsl:call-template>
         </xsl:when>
         <xsl:when test="$template = 'rule'">
            <!-- a validation rule with a mistake is left out of rules.json, with a warning (see "template") -->
            <xsl:call-template name="rule">
               <xsl:with-param name="root" select="$root"/>
               <xsl:with-param name="name" select="$name"/>
               <xsl:with-param name="owner" select="$owner"/>
               <xsl:with-param name="view" select="$view"/>
               <xsl:with-param name="scope" select="$scope"/>
               <xsl:with-param name="where" select="$where"/>
               <xsl:with-param name="diagramTypes" select="$diagramTypes"/>
            </xsl:call-template>
         </xsl:when>
         <xsl:when test="$template = 'view'">
            <xsl:if test="exists($sources) or exists($targets)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a view template) can't have elements named {source} or {target}: it is copied as it is.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="typed" select="$owner/property[lower-case(normalize-space(@key)) = 'diagramtype']"/>
            <xsl:if test="count($typed) != 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a view template) needs one "diagramType" property: the diagram type of the views it is used for.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="type" select="f:typeName(string($typed/@value), $where || ' (a view template): diagramType', $diagramTypes)"/>
            <xsl:variable name="same" select="$model//element[@xsi:type = 'archimate:ArchimateDiagramModel']
                  [property[lower-case(normalize-space(@key)) = 'template' and lower-case(normalize-space(@value)) = 'view']
                  and property[lower-case(normalize-space(@key)) = 'diagramtype' and f:typeKey(@value) = f:typeKey($type)]]"/>
            <xsl:if test="count($same) > 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: the views <xsl:value-of select="for $v in $same return '&quot;' || normalize-space($v/@name) || '&quot;'" separator=", "/> are all view templates of "<xsl:value-of select="$type"/>": keep one per diagram type.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <viewTemplate name="{$name}" view="{$view/@id}" diagramType="{$type}"/>
         </xsl:when>
         <xsl:when test="$template = 'application-pattern'">
            <!-- what Suggest application patterns matches: the name and the documentation of the
                 view or grouping (the owner) -->
            <xsl:variable name="documentation" select="normalize-space(string-join($owner/documentation, ' '))"/>
            <xsl:if test="$documentation = ''">
               <xsl:call-template name="config-note"><xsl:with-param name="text"><xsl:value-of select="$where"/> (an application pattern) has no documentation: only its name is matched. Describe it in the documentation of the <xsl:value-of select="if ($scope = '') then 'view' else 'grouping'"/>.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <application-pattern name="{$name}" view="{$view/@id}">
               <xsl:if test="$scope != ''">
                  <xsl:attribute name="scope" select="$scope"/>
               </xsl:if>
               <xsl:value-of select="$documentation"/>
            </application-pattern>
         </xsl:when>
         <xsl:when test="$template = ('technical-pattern', 'pattern')">
            <!-- targets: one {target}, or {target1} to {targetN} (N at least 2), each once; their keys
                 (target, target1, target2...) in order -->
            <xsl:variable name="targetKeys" select="for $t in $targets return 'target' || replace(normalize-space($t/@name), '^\{target|\}$', '')"/>
            <xsl:variable name="numbered" select="$targetKeys[. != 'target']"/>
            <xsl:if test="count($sources) != 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technical pattern) must have exactly one element named {source} (it has <xsl:value-of select="count($sources)"/>; one element can be drawn several times).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:choose>
               <xsl:when test="empty($numbered)">
                  <xsl:if test="count($targets) != 1">
                     <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technical pattern) must have exactly one element named {target}, or {target1}, {target2}... for several targets (it has <xsl:value-of select="count($targets)"/>).</xsl:with-param></xsl:call-template>
                  </xsl:if>
               </xsl:when>
               <xsl:when test="$targetKeys = 'target'">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technical pattern) has {target} and numbered targets: name them {target1}, {target2}... only.</xsl:with-param></xsl:call-template>
               </xsl:when>
               <xsl:when test="count($numbered) = 1">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technical pattern) has only {<xsl:value-of select="$numbered"/>}: name it {target}, or add {target2}.</xsl:with-param></xsl:call-template>
               </xsl:when>
               <xsl:when test="some $i in 1 to count($numbered) satisfies not(('target' || $i) = $numbered)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technical pattern): its targets must be {target1} to {target<xsl:value-of select="count($numbered)"/>}, each once (it has <xsl:value-of select="for $k in $numbered return '{' || $k || '}'" separator=", "/>).</xsl:with-param></xsl:call-template>
               </xsl:when>
            </xsl:choose>
            <!-- {source} may be drawn several times (each figure with its own label); a target only once -->
            <xsl:for-each select="$targets[count($root//child[@archimateElement = current()/@id]) > 1]">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> draws <xsl:value-of select="normalize-space(@name)"/> more than once: draw each target once ({source} can be drawn several times).</xsl:with-param></xsl:call-template>
            </xsl:for-each>
            <!-- matching rules (optional; Generate applies only patterns with some): the view's /
                 grouping's properties other than template: connectionType (relationship types,
                 comma-separated) and any other property the relationship itself must have (e.g.
                 protocol = REST); then {source}'s properties for the relationship's source and
                 {target}'s for its target (source.<property> / target.<property> on the view or
                 grouping work too) -->
            <xsl:variable name="rules" select="$owner/property[normalize-space(@key) != '' and not(lower-case(normalize-space(@key)) = ('template', 'status'))]"/>
            <xsl:variable name="typeRules" select="$rules[lower-case(normalize-space(@key)) = 'connectiontype']"/>
            <xsl:variable name="match" select="$rules except $typeRules"/>
            <!-- source.<property> / target.<property> are on the ends; any other is on the relationship itself (e.g. protocol) -->
            <xsl:variable name="empties" select="$rules[normalize-space(@value) = '']"/>
            <xsl:if test="exists($empties)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technical pattern): the rule "<xsl:value-of select="normalize-space($empties[1]/@key)"/>" has no value. Give the value it must have, or remove the property.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="count($typeRules) > 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technical pattern) has several "connectionType" properties: give one, with the types separated by commas.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="relationshipTypes" as="xs:string*">
               <xsl:for-each select="tokenize(string($typeRules/@value), ',')[normalize-space(.) != '']">
                  <xsl:variable name="raw" select="normalize-space(.)"/>
                  <xsl:variable name="pascal" select="string-join(for $part in tokenize(replace($raw, '\s+', '-'), '-')[. != ''] return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
                  <xsl:variable name="full" select="if (ends-with(lower-case($pascal), 'relationship')) then $pascal else $pascal || 'Relationship'"/>
                  <xsl:variable name="type" select="$relationshipNames[lower-case(.) = lower-case($full)][1]"/>
                  <xsl:if test="empty($type)">
                     <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technical pattern): connectionType "<xsl:value-of select="$raw"/>" is not an ArchiMate relationship. Use names such as flow, serving, triggering, separated by commas.</xsl:with-param></xsl:call-template>
                  </xsl:if>
                  <xsl:sequence select="$type"/>
               </xsl:for-each>
            </xsl:variable>
            <pattern kind="technical" name="{$name}" view="{$view/@id}"
                  source="{substring-after($sources/@xsi:type, ':')}"
                  target="{substring-after(($targets[normalize-space(@name) = ('{target}', '{target1}')], $targets)[1]/@xsi:type, ':')}">
               <xsl:if test="$scope != ''">
                  <xsl:attribute name="scope" select="$scope"/>
               </xsl:if>
               <xsl:if test="$application != ''">
                  <xsl:attribute name="application" select="$application"/>
               </xsl:if>
               <xsl:if test="exists($relationshipTypes)">
                  <xsl:attribute name="relationships" select="string-join(distinct-values($relationshipTypes), ' ')"/>
               </xsl:if>
               <xsl:for-each select="$match">
                  <xsl:variable name="key" select="normalize-space(@key)"/>
                  <xsl:variable name="end" select="lower-case(substring-before($key, '.'))"/>
                  <xsl:choose>
                     <xsl:when test="$end = 'source' and normalize-space(substring-after($key, '.')) != ''">
                        <match end="{$end}" key="{normalize-space(substring-after($key, '.'))}" value="{normalize-space(@value)}"/>
                     </xsl:when>
                     <!-- target.<property>: for every target; target1.<property>...: for that one -->
                     <xsl:when test="$end = 'target' and normalize-space(substring-after($key, '.')) != ''">
                        <xsl:variable name="rule" select="."/>
                        <xsl:for-each select="$targetKeys">
                           <match end="{.}" key="{normalize-space(substring-after($key, '.'))}" value="{normalize-space($rule/@value)}"/>
                        </xsl:for-each>
                     </xsl:when>
                     <xsl:when test="matches($end, '^target[1-9][0-9]*$') and normalize-space(substring-after($key, '.')) != ''">
                        <xsl:if test="not($end = $targetKeys)">
                           <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technical pattern): the rule "<xsl:value-of select="$key"/>" is for {<xsl:value-of select="$end"/>}, which the pattern doesn't have.</xsl:with-param></xsl:call-template>
                        </xsl:if>
                        <match end="{$end}" key="{normalize-space(substring-after($key, '.'))}" value="{normalize-space(@value)}"/>
                     </xsl:when>
                     <xsl:otherwise>
                        <match end="relationship" key="{$key}" value="{normalize-space(@value)}"/>
                     </xsl:otherwise>
                  </xsl:choose>
               </xsl:for-each>
               <!-- what the relationship's source and target must have: the properties of {source} and
                    {target} on the pattern (they are matching rules, never copied onto the elements) -->
               <xsl:for-each select="$sources/property[normalize-space(@key) != '' and normalize-space(@value) != '']">
                  <match end="source" key="{normalize-space(@key)}" value="{normalize-space(@value)}"/>
               </xsl:for-each>
               <xsl:for-each select="$targets">
                  <xsl:variable name="key" select="'target' || replace(normalize-space(@name), '^\{target|\}$', '')"/>
                  <xsl:for-each select="property[normalize-space(@key) != '' and normalize-space(@value) != '']">
                     <match end="{$key}" key="{normalize-space(@key)}" value="{normalize-space(@value)}"/>
                  </xsl:for-each>
               </xsl:for-each>
               <!-- several targets: each with its key and type (target is then the first one's) -->
               <xsl:if test="exists($numbered)">
                  <xsl:for-each select="1 to count($numbered)">
                     <xsl:variable name="t" select="$targets[normalize-space(@name) = '{target' || current() || '}'][1]"/>
                     <target key="target{.}" type="{substring-after($t/@xsi:type, ':')}"/>
                  </xsl:for-each>
               </xsl:if>
            </pattern>
         </xsl:when>
         <xsl:otherwise>
            <xsl:if test="count($sources) != 1 or count($targets) != 0">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technology stack) must have exactly one element named {source} (drawn once or more) and none named {target} (it has <xsl:value-of select="count($sources)"/> and <xsl:value-of select="count($targets)"/>).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <!-- the matching rules are the view's / grouping's properties; {source}'s own properties
                 are not rules: they are copied onto each element the stack is applied to -->
            <xsl:variable name="rules" select="$owner/property[normalize-space(@key) != '' and not(lower-case(normalize-space(@key)) = ('template', 'status'))]"/>
            <xsl:variable name="typeRules" select="$rules[lower-case(normalize-space(@key)) = 'elementtype']"/>
            <xsl:variable name="match" select="$rules except $typeRules"/>
            <xsl:if test="count($typeRules) > 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technology stack) has several "elementType" properties: give one, with the types separated by commas.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="types" as="xs:string*">
               <xsl:for-each select="tokenize(string($typeRules/@value), ',')[normalize-space(.) != '']">
                  <xsl:variable name="raw" select="normalize-space(.)"/>
                  <xsl:variable name="pascal" select="string-join(for $part in tokenize(replace($raw, '\s+', '-'), '-')[. != ''] return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
                  <xsl:variable name="type" select="$allElements[lower-case(.) = lower-case($pascal)][1]"/>
                  <xsl:if test="empty($type)">
                     <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technology stack): elementType "<xsl:value-of select="$raw"/>" is not an ArchiMate element type. Use names such as application-component, node or ApplicationComponent, separated by commas.</xsl:with-param></xsl:call-template>
                  </xsl:if>
                  <xsl:sequence select="$type"/>
               </xsl:for-each>
            </xsl:variable>
            <xsl:if test="exists($typeRules) and empty($types)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technology stack): elementType is empty. Give the element types it fits, e.g. application-component, node.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="empties" select="$match[normalize-space(@value) = '']"/>
            <xsl:if test="exists($empties)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technology stack): the rule "<xsl:value-of select="normalize-space($empties[1]/@key)"/>" has no value. Give the value an element must have, or remove the property.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="empty($rules)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> (a technology stack): give the <xsl:value-of select="if ($scope = '') then 'view' else 'grouping'"/> its matching rules as properties: elementType (e.g. application-component, node) and the properties an element must have, e.g. technology-stack = java.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="sourceType" select="substring-after($sources/@xsi:type, ':')"/>
            <stack name="{$name}" view="{$view/@id}" source="{$sourceType}"
                  types="{string-join(distinct-values(if (exists($types)) then $types else $sourceType), ' ')}">
               <xsl:if test="$scope != ''">
                  <xsl:attribute name="scope" select="$scope"/>
               </xsl:if>
               <xsl:if test="$application != ''">
                  <xsl:attribute name="application" select="$application"/>
               </xsl:if>
               <xsl:for-each select="$match">
                  <match key="{normalize-space(@key)}" value="{normalize-space(@value)}"/>
               </xsl:for-each>
            </stack>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:template>
</xsl:stylesheet>
